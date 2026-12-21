#pragma region LIBRARIES
#include <Arduino.h>
#include <WiFi.h>
#include <PubSubClient.h>
#include <SPI.h>
#include <MFRC522.h>
#include <DHT.h>
#include <ESP32Servo.h>
#include <Wire.h>
#include <Adafruit_GFX.h>
#include <Adafruit_SSD1306.h>
#include <secrets.h>
#pragma endregion

#pragma region DEFINITIONS

// ==================== Wi-Fi ====================

#define WIFI_SSID "Wokwi-GUEST"
#define WIFI_PASSWORD ""

// ==================== MQTT =====================

#define MQTT_CLIENT_ID "smart-building-esp32"

#define MQTT_TOPIC_TELEMETRY "ttpu/building/security/telemetry"
#define MQTT_TOPIC_EVENTS "ttpu/building/security/events"
#define MQTT_TOPIC_COMMANDS "ttpu/building/security/commands"
#define MQTT_TOPIC_STATE "ttpu/building/security/state"

// ==================== RFID (MFRC522) ====================
#define RFID_SCK_PIN 18
#define RFID_MISO_PIN 19
#define RFID_MOSI_PIN 23
#define RFID_SS_PIN 25
#define RFID_RST_PIN 26

// ==================== HC-SR04 (Door / Object Sensor) ====================
#define ULTRASONIC_TRIG_PIN 16
#define ULTRASONIC_ECHO_PIN 17
#define ULTRASONIC_MAX_DISTANCE 200
#define DOOR_OPEN_DISTANCE_CM 15 // Если расстояние > 15 см при закрытом замке - дверь открыта

// ==================== PIR ====================
#define PIR_PIN 14

// ==================== Servo ====================
#define SERVO_PIN 13
#define SERVO_LOCKED_ANGLE 0
#define SERVO_UNLOCKED_ANGLE 90

// ==================== DHT22 ====================
#define DHT_PIN 27
#define DHT_TYPE DHT22

// ==================== MQ-2 ====================
#define MQ2_PIN 34
#define MQ2_THRESHOLD 3800       // Порог срабатывания тревоги
#define MQ2_CLEAR_THRESHOLD 3700 // Порог сброса тревоги (гистерезис)

// ==================== Buzzer & LED ====================
#define BUZZER_PIN 4
#define LED_PIN 32

// ==================== OLED SSD1306 ====================
#define OLED_SDA_PIN 21
#define OLED_SCL_PIN 22
#define OLED_WIDTH 128
#define OLED_HEIGHT 64
#define OLED_I2C_ADDRESS 0x3C

// ==================== Timings & Constants ====================
#define SENSOR_UPDATE_INTERVAL 100
#define MQTT_RECONNECT_INTERVAL 5000
#define WIFI_CONNECT_TIMEOUT 10000

#define ALARM_DURATION 1000
#define DOOR_UNLOCK_DURATION 5000

#define RFID_UID_SIZE 4

#pragma endregion

#pragma region SINGLETONES
// ==================== Objects ====================
WiFiClient espClient;
PubSubClient mqttClient(espClient);

MFRC522 rfid(RFID_SS_PIN, RFID_RST_PIN);
DHT dht(DHT_PIN, DHT_TYPE);
Servo doorServo;

Adafruit_SSD1306 display(OLED_WIDTH, OLED_HEIGHT, &Wire, -1);
#pragma endregion

#pragma region GLOBAL_VARIABLES
// ==================== Global Vars =======================
unsigned long lastMQTTAttempt = 0;
unsigned long lastSensorUpdate = 0;

bool securityArmed = false;
bool alarmActive = false;
bool doorUnlocked = false;
bool gasAlarmLatched = false; // Флаг удержания тревоги по газу (гистерезис)

unsigned long doorUnlockTime = 0;
unsigned long alarmStartTime = 0;

// Sensor values
float temperature = 0.0f;
float humidity = 0.0f;
int gasLevel = 0;
int distance = 0;
bool motionDetected = false;
#pragma endregion

// ==================== RFID Authorization ====================
const byte authorizedUID[][RFID_UID_SIZE] = {
    {0x01, 0x02, 0x03, 0x04}};

const byte authorizedUIDCount = sizeof(authorizedUID) / sizeof(authorizedUID[0]);

#pragma region DEFINED_FUNCTIONS
// ==================== Function Prototypes ====================
void reconnectMQTT();
void mqttCallback(char *topic, byte *payload, unsigned int length);

void handleRFID();
bool checkUIDAuthorized(const byte *uid, byte size);
void readSensors();
void publishTelemetry();
void publishEvent(const char *event);

void updateDisplay();
void updateSecuritySystem();
void updateDoorLock();
void updateAlarm();

int readUltrasonicDistance();
void unlockDoor();
void lockDoor();
void activateAlarm(const char *reasonEvent = nullptr);
void deactivateAlarm();
#pragma endregion

// ==================== Setup =====================
void setup()
{
  Serial.begin(115200);

  // 1. Инициализация GPIO
  pinMode(PIR_PIN, INPUT);
  pinMode(ULTRASONIC_TRIG_PIN, OUTPUT);
  pinMode(ULTRASONIC_ECHO_PIN, INPUT);
  pinMode(MQ2_PIN, INPUT);
  pinMode(BUZZER_PIN, OUTPUT);
  pinMode(LED_PIN, OUTPUT);

  digitalWrite(ULTRASONIC_TRIG_PIN, LOW);
  digitalWrite(BUZZER_PIN, LOW);
  digitalWrite(LED_PIN, LOW);

  analogReadResolution(12);

  // Резервируем PWM-таймеры для ESP32Servo, чтобы tone() не конфликтовал с сервоприводом
  ESP32PWM::allocateTimer(0);
  ESP32PWM::allocateTimer(1);

  doorServo.setPeriodHertz(50);
  doorServo.attach(SERVO_PIN, 500, 2400);
  lockDoor(); // Начальное состояние: дверь закрыта

  // 2. Инициализация датчиков и RFID
  dht.begin();

  SPI.begin(RFID_SCK_PIN, RFID_MISO_PIN, RFID_MOSI_PIN, RFID_SS_PIN);
  rfid.PCD_Init();

  // 3. Инициализация OLED
  Wire.begin(OLED_SDA_PIN, OLED_SCL_PIN);
  if (!display.begin(SSD1306_SWITCHCAPVCC, OLED_I2C_ADDRESS))
  {
    Serial.println("OLED initialization failed!");
  }
  else
  {
    display.clearDisplay();
    display.setTextSize(1);
    display.setTextColor(SSD1306_WHITE);
    display.setCursor(0, 0);
    display.println("SMART BUILDING");
    display.println("Initializing...");
    display.display();
  }

  // Начальное состояние безопасности
  securityArmed = false;
  alarmActive = false;
  gasAlarmLatched = false;

  // 4. Неблокирующее по таймауту подключение к Wi-Fi
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  Serial.print("Connecting to Wi-Fi");

  unsigned long wifiStart = millis();
  while (WiFi.status() != WL_CONNECTED && (millis() - wifiStart < WIFI_CONNECT_TIMEOUT))
  {
    delay(250);
    Serial.print(".");
  }

  if (WiFi.status() == WL_CONNECTED)
  {
    Serial.println("\nWi-Fi connected! IP: " + WiFi.localIP().toString());
  }
  else
  {
    Serial.println("\nWi-Fi offline! Running in autonomous local mode.");
  }

  mqttClient.setKeepAlive(3);

  // 5. Настройка MQTT
  mqttClient.setServer(MQTT_BROKER, MQTT_PORT);
  mqttClient.setCallback(mqttCallback);

  // Первичное чтение датчиков и отрисовка экрана
  readSensors();
  updateDisplay();

  Serial.println("Hardware initialization completed!");
}

// ==================== Main Loop =====================
void loop()
{
  // Поддержание MQTT (если есть Wi-Fi)
  if (WiFi.status() == WL_CONNECTED)
  {
    if (!mqttClient.connected())
    {
      if (millis() - lastMQTTAttempt >= MQTT_RECONNECT_INTERVAL)
      {
        lastMQTTAttempt = millis();
        reconnectMQTT();
      }
    }
    else
    {
      mqttClient.loop();
    }
  }

  // Проверка RFID-карт в реальном времени
  handleRFID();

  // Периодический опрос датчиков, обновление экрана и телеметрии
  unsigned long currentMillis = millis();
  if (currentMillis - lastSensorUpdate >= SENSOR_UPDATE_INTERVAL)
  {
    lastSensorUpdate = currentMillis;

    readSensors();
    publishTelemetry();
    updateDisplay();
  }

  // Автономная логика безопасности и исполнительных механизмов
  updateSecuritySystem();
  updateDoorLock();
  updateAlarm();
}

// ==================== MQTT =====================
void reconnectMQTT()
{
  if (WiFi.status() != WL_CONNECTED)
    return;

  Serial.print("Connecting to MQTT...");
  if (mqttClient.connect(
          MQTT_CLIENT_ID,
          MQTT_USERNAME,
          MQTT_PASSWORD,
          MQTT_TOPIC_STATE, // willTopic
          1,                // willQoS
          true,             // willRetain
          "offline"))       // willMessage
  {
    mqttClient.subscribe(MQTT_TOPIC_COMMANDS);
    mqttClient.publish(MQTT_TOPIC_STATE, "online", true);
    publishEvent("device_online");
  }
  else
  {
    Serial.print(" failed, state: ");
    Serial.println(mqttClient.state());
  }
}

void mqttCallback(char *topic, byte *payload, unsigned int length)
{
  if (String(topic) != MQTT_TOPIC_COMMANDS)
    return;

  String message;
  message.reserve(length);
  for (unsigned int i = 0; i < length; i++)
    message += (char)payload[i];
  message.trim();

  if (message == "ARM")
  {
    securityArmed = true;
    publishEvent("security_armed");
    updateDisplay();
  }
  else if (message == "DISARM")
  {
    securityArmed = false;
    gasAlarmLatched = false; // Ручной сброс тревоги пользователем
    deactivateAlarm();
    publishEvent("security_disarmed");
    updateDisplay();
  }
  else if (message == "UNLOCK")
  {
    unlockDoor();
    publishEvent("remote_door_unlock");
    updateDisplay();
  }
  else if (message == "LOCK")
  {
    lockDoor();
    publishEvent("remote_door_lock");
    updateDisplay();
  }
}

// ==================== RFID Access Control =====================
bool checkUIDAuthorized(const byte *uid, byte size)
{
  if (size != RFID_UID_SIZE)
    return false;

  for (byte card = 0; card < authorizedUIDCount; card++)
  {
    bool match = true;
    for (byte i = 0; i < RFID_UID_SIZE; i++)
    {
      if (uid[i] != authorizedUID[card][i])
      {
        match = false;
        break;
      }
    }
    if (match)
      return true;
  }
  return false;
}

void handleRFID()
{
  if (!rfid.PICC_IsNewCardPresent() || !rfid.PICC_ReadCardSerial())
    return;

  bool authorized = checkUIDAuthorized(rfid.uid.uidByte, rfid.uid.size);

  if (authorized)
  {
    securityArmed = false;
    gasAlarmLatched = false;
    deactivateAlarm();
    unlockDoor();

    publishEvent("authorized_rfid_access");
    Serial.println("RFID: Access granted");
  }
  else
  {
    // По ТЗ: неизвестная карта оставляет дверь закрытой, включает тревогу и шлет событие
    lockDoor();
    activateAlarm("unauthorized_rfid_access");
    Serial.println("RFID: Access denied! Alarm triggered.");
  }

  updateDisplay();

  rfid.PICC_HaltA();
  rfid.PCD_StopCrypto1();
}

// ==================== Sensors =====================
int readUltrasonicDistance()
{
  digitalWrite(ULTRASONIC_TRIG_PIN, LOW);
  delayMicroseconds(2);
  digitalWrite(ULTRASONIC_TRIG_PIN, HIGH);
  delayMicroseconds(10);
  digitalWrite(ULTRASONIC_TRIG_PIN, LOW);

  unsigned long duration = pulseIn(ULTRASONIC_ECHO_PIN, HIGH, 25000);
  if (duration == 0)
    return -1;

  int cm = (int)(duration * 0.0343f / 2.0f);
  return (cm > ULTRASONIC_MAX_DISTANCE) ? ULTRASONIC_MAX_DISTANCE : cm;
}

void readSensors()
{
  float newTemperature = dht.readTemperature();
  float newHumidity = dht.readHumidity();

  if (!isnan(newTemperature))
    temperature = newTemperature;
  if (!isnan(newHumidity))
    humidity = newHumidity;

  gasLevel = analogRead(MQ2_PIN);
  distance = readUltrasonicDistance();
  motionDetected = (digitalRead(PIR_PIN) == HIGH);

  Serial.printf("T:%.1fC H:%.1f%% Gas:%d Dist:%dcm Motion:%d\n",
                temperature, humidity, gasLevel, distance, motionDetected);
}

// ==================== Telemetry & Events =====================
void publishTelemetry()
{
  if (!mqttClient.connected())
    return;

  char payload[256];
  snprintf(payload, sizeof(payload),
           "{\"temperature\":%.1f,\"humidity\":%.1f,\"gas_level\":%d,\"distance\":%d,"
           "\"motion\":%s,\"security_armed\":%s,\"alarm_active\":%s,\"door_unlocked\":%s}",
           temperature,
           humidity,
           gasLevel,
           distance,
           motionDetected ? "true" : "false",
           securityArmed ? "true" : "false",
           alarmActive ? "true" : "false",
           doorUnlocked ? "true" : "false");

  mqttClient.publish(MQTT_TOPIC_TELEMETRY, payload);
}

void publishEvent(const char *event)
{
  if (!mqttClient.connected())
    return;

  char payload[96];
  snprintf(payload, sizeof(payload), "{\"event\":\"%s\"}", event);
  mqttClient.publish(MQTT_TOPIC_EVENTS, payload);
}

// ==================== OLED Display =====================
void updateDisplay()
{
  display.clearDisplay();
  display.setCursor(0, 0);

  // 8 строк по 8 пикселей = ровно 64 пикселя по высоте экрана
  display.println("SMART BUILDING");
  display.printf("Temp: %.1f C\n", temperature);
  display.printf("Humidity: %.1f %%\n", humidity);
  display.printf("Gas: %d\n", gasLevel);
  display.printf("Motion: %s\n", motionDetected ? "YES" : "NO");
  display.printf("Security: %s\n", securityArmed ? "ARMED" : "DISARMED");
  display.printf("Door: %s\n", doorUnlocked ? "UNLOCKED" : "LOCKED");
  display.printf("Alarm: %s\n", alarmActive ? "ACTIVE" : "OFF");

  display.display();
}

// ==================== Security & Actuators =====================
void updateSecuritySystem()
{
  // 1. Проверка газа с гистерезисом (работает независимо от режима охраны)
  if (gasLevel >= MQ2_THRESHOLD)
  {
    if (!gasAlarmLatched)
    {
      gasAlarmLatched = true;
      activateAlarm("gas_threshold_exceeded");
      Serial.println("[SECURITY] Gas threshold exceeded!");
    }
  }
  else if (gasLevel <= MQ2_CLEAR_THRESHOLD && gasAlarmLatched)
  {
    gasAlarmLatched = false;
    Serial.println("[SECURITY] Gas level normalized.");
  }

  // 2. Проверка периметра при включенной охране
  if (securityArmed)
  {
    if (motionDetected && !alarmActive)
    {
      activateAlarm("motion_detected");
      Serial.println("[SECURITY] Motion detected while armed!");
    }

    // Контроль несанкционированного открытия двери через HC-SR04
    if (!doorUnlocked && distance > DOOR_OPEN_DISTANCE_CM && !alarmActive)
    {
      activateAlarm("unauthorized_door_open");
      Serial.println("[SECURITY] Unauthorized door opening!");
    }
  }
}

void unlockDoor()
{
  doorServo.write(SERVO_UNLOCKED_ANGLE);
  doorUnlocked = true;
  doorUnlockTime = millis();
}

void lockDoor()
{
  doorServo.write(SERVO_LOCKED_ANGLE);
  doorUnlocked = false;
}

void updateDoorLock()
{
  if (!doorUnlocked)
    return;

  if (millis() - doorUnlockTime >= DOOR_UNLOCK_DURATION)
  {
    lockDoor();
    publishEvent("door_locked_automatically");
    updateDisplay();
  }
}

void activateAlarm(const char *reasonEvent)
{
  bool wasInactive = !alarmActive;

  alarmActive = true;
  alarmStartTime = millis(); // Продлеваем таймер тревоги, пока угроза сохраняется

  tone(BUZZER_PIN, 2000);
  digitalWrite(LED_PIN, HIGH);

  if (wasInactive)
  {
    Serial.println("[ALARM] Activated!");
    updateDisplay();
  }

  if (reasonEvent != nullptr)
  {
    publishEvent(reasonEvent);
  }
}

void deactivateAlarm()
{
  if (!alarmActive)
    return;

  alarmActive = false;
  noTone(BUZZER_PIN);
  digitalWrite(LED_PIN, LOW);

  Serial.println("[ALARM] Deactivated!");
}

void updateAlarm()
{
  if (!alarmActive)
    return;

  // Не отключаем сигнализацию по таймауту, пока превышен порог газа (гистерезис)
  if (gasAlarmLatched)
    return;

  if (millis() - alarmStartTime >= ALARM_DURATION)
  {
    deactivateAlarm();
    publishEvent("alarm_timeout");
    updateDisplay();
  }
}