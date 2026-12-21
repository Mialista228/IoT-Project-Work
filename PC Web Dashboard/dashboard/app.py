import json
import sqlite3
import threading
import time
from datetime import datetime
from flask import Flask, render_template, jsonify, send_from_directory
from flask_socketio import SocketIO
import paho.mqtt.client as mqtt
from winotify import Notification, audio
from config import (
    MQTT_BROKER,
    MQTT_PORT,
    MQTT_USERNAME,
    MQTT_PASSWORD,
    FLASK_SECRET_KEY
)

# ==================== Конфигурация уведомления =======================

CRITICAL_EVENTS = {
    "gas_threshold_exceeded": "Превышен порог газа (MQ-2)!",
    "motion_detected": "Обнаружено движение на охраняемом объекте!",
    "unauthorized_rfid_access": "Попытка доступа по неизвестной RFID-карте!",
    "unauthorized_door_open": "Несанкционированное открытие двери!",
}

def send_windows_alert(title: str, message: str):
    def _notify():
        toast = Notification(
            app_id="Smart Building Security",
            title=title,
            msg=message,
            duration="long",  # Уведомление висит дольше обычного (~25 сек)
        )
        # Стандартный тревожный системный звук Windows
        toast.set_audio(audio.LoopingAlarm, loop=False)
        toast.add_actions(label="Открыть панель управления", launch="http://localhost:5000")
        toast.show()

    threading.Thread(target=_notify, daemon=True).start()

# ==================== Конфигурация MQTT ====================

MQTT_TOPIC_TELEMETRY = "ttpu/building/security/telemetry"
MQTT_TOPIC_EVENTS = "ttpu/building/security/events"
MQTT_TOPIC_COMMANDS = "ttpu/building/security/commands"
MQTT_TOPIC_STATE = "ttpu/building/security/state"

DB_PATH = "security_logs.db"

# ==================== Инициализация Flask & SocketIO ====================
app = Flask(__name__)
app.config["SECRET_KEY"] = FLASK_SECRET_KEY
socketio = SocketIO(app, cors_allowed_origins="*", async_mode="threading")

latest_telemetry = {
    "temperature": 0.0,
    "humidity": 0.0,
    "gas_level": 0,
    "distance": 0,
    "motion": False,
    "security_armed": False,
    "alarm_active": False,
    "door_unlocked": False,
    "device_online": False,
}

db_lock = threading.Lock()

last_seen_ts = 0.0
OFFLINE_TIMEOUT = 5.0  # Секунд без телеметрии до перехода в OFFLINE


# ==================== Работа с SQLite (WAL-режим) ====================
def init_db():
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute("PRAGMA journal_mode=WAL;")
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS events (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                timestamp TEXT NOT NULL,
                event_name TEXT NOT NULL,
                details TEXT
            )
            """
        )
        conn.commit()
        conn.close()


def log_event(event_name: str, details: str = "") -> dict:
    ts = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        cursor = conn.cursor()
        cursor.execute(
            "INSERT INTO events (timestamp, event_name, details) VALUES (?, ?, ?)",
            (ts, event_name, details),
        )
        event_id = cursor.lastrowid
        conn.commit()
        conn.close()
    return {"id": event_id, "timestamp": ts, "event": event_name, "details": details}


def get_recent_events(limit: int = 50) -> list:
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        cursor = conn.cursor()
        cursor.execute(
            "SELECT id, timestamp, event_name, details FROM events ORDER BY id DESC LIMIT ?",
            (limit,),
        )
        rows = cursor.fetchall()
        conn.close()
    return [
        {"id": r[0], "timestamp": r[1], "event": r[2], "details": r[3]} for r in rows
    ]


# ==================== MQTT Клиент ====================
mqtt_client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2)

def watchdog_loop():
    while True:
        time.sleep(1.0)
        if latest_telemetry["device_online"] and last_seen_ts > 0:
            if (time.time() - last_seen_ts) > OFFLINE_TIMEOUT:
                latest_telemetry["device_online"] = False
                socketio.emit("device_state", {"device_online": False})
                saved = log_event("device_offline", "Telemetry timeout")
                socketio.emit("new_event", saved)

if MQTT_USERNAME:
    mqtt_client.username_pw_set(MQTT_USERNAME, MQTT_PASSWORD)


def on_connect(client, userdata, flags, reason_code, properties):
    if reason_code == 0:
        print("[MQTT] Connected to broker")
        client.subscribe(
            [
                (MQTT_TOPIC_TELEMETRY, 0),
                (MQTT_TOPIC_EVENTS, 1),
                (MQTT_TOPIC_STATE, 1),
            ]
        )
    else:
        print(f"[MQTT] Connection failed: {reason_code}")


def on_message(client, userdata, msg):
    topic = msg.topic
    raw_payload = msg.payload.decode("utf-8", errors="ignore").strip()

    # 1. Обработка статуса устройства (online / offline или JSON)
    if topic == MQTT_TOPIC_STATE:
        is_online = False
        if raw_payload.lower() in {"online", "1", "true"}:
            is_online = True
        elif raw_payload.startswith("{"):
            try:
                state_data = json.loads(raw_payload)
                is_online = bool(
                    state_data.get("online", state_data.get("state") == "online")
                )
            except json.JSONDecodeError:
                pass

        latest_telemetry["device_online"] = is_online
        socketio.emit("device_state", {"device_online": is_online})
        saved = log_event(f"device_{'online' if is_online else 'offline'}", raw_payload)
        socketio.emit("new_event", saved)
        return

    # 2. Обработка телеметрии и событий (JSON)
    try:
        data = json.loads(raw_payload)
    except json.JSONDecodeError:
        print(f"[MQTT] Invalid JSON on {topic}: {raw_payload}")
        return

    if topic == MQTT_TOPIC_TELEMETRY:
        latest_telemetry.update(data)
        latest_telemetry["device_online"] = True
        socketio.emit("telemetry_update", latest_telemetry)

    elif topic == MQTT_TOPIC_EVENTS:
        event_name = data.get("event", "unknown_event")
        if event_name == "device_online":
            latest_telemetry["device_online"] = True
            socketio.emit("device_state", {"device_online": True})

        # Отправка Toast-уведомления Windows при тревоге
        if event_name in CRITICAL_EVENTS:
            send_windows_alert(
                title="ТРЕВОГА: Smart Building",
                message=CRITICAL_EVENTS[event_name],
            )

        saved_event = log_event(event_name, raw_payload)
        socketio.emit("new_event", saved_event)


mqtt_client.on_connect = on_connect
mqtt_client.on_message = on_message


def start_mqtt():
    mqtt_client.connect_async(MQTT_BROKER, MQTT_PORT, keepalive=30)
    mqtt_client.loop_start()
    threading.Thread(target=watchdog_loop, daemon=True).start()


# ==================== Маршруты Flask & WebSocket ====================
@app.route("/")
def index():
    return render_template("index.html")

@app.route("/font/<path:filename>")
def serve_font(filename):
    return send_from_directory("font", filename)


@app.route("/api/init")
def api_init():
    return jsonify({"telemetry": latest_telemetry, "events": get_recent_events(50)})


@socketio.on("send_command")
def handle_command(data):
    cmd = str(data.get("command", "")).strip().upper()
    if cmd in {"ARM", "DISARM", "UNLOCK", "LOCK"}:
        mqtt_client.publish(MQTT_TOPIC_COMMANDS, cmd, qos=1)
        saved = log_event(f"dashboard_cmd_{cmd.lower()}", f"Sent command: {cmd}")
        socketio.emit("new_event", saved)


if __name__ == "__main__":
    init_db()
    start_mqtt()
    socketio.run(app, host="0.0.0.0", port=5000, debug=False, allow_unsafe_werkzeug=True)