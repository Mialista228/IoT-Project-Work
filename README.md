# Smart Building Security System

An IoT-based smart building security system built around an ESP32 microcontroller. The project combines RFID-based access control, environmental monitoring, intrusion detection, and remote management through an Android application and a Python web dashboard.

## Overview

The system is designed to provide basic building security and remote monitoring capabilities.

It consists of three main components:

- **ESP32 Firmware** — handles sensors, RFID authentication, door locking, and alarm logic.
- **Android Application** — provides a mobile interface for monitoring and controlling the system.
- **Python Web Dashboard** — provides a browser-based interface for remote monitoring and management.

All components communicate through an MQTT broker using the publish/subscribe messaging model.

## Features

### Security and Access Control
- RFID card authentication.
- Authorized and unauthorized access detection.
- Automatic door locking.
- Remote door lock and unlock commands.
- Security system ARM / DISARM controls.
- Motion detection and intrusion alerts.
- Gas and smoke threshold monitoring.
- Audible and visual alarm notifications.

### Environmental Monitoring
- Temperature monitoring.
- Humidity monitoring.
- Gas sensor readings.
- Distance measurements.
- Motion detection status.

### Remote Management
- Android application for mobile control.
- Web dashboard for browser-based access.
- Real-time MQTT communication.
- Device status synchronization.
- Security event notifications.

## System Architecture

```text
                 ┌─────────────────────┐
                 │   Android App       │
                 │   Kotlin / Compose  │
                 └──────────┬──────────┘
                            │
                            │ MQTT
                            │
┌───────────────────┐       ▼       ┌─────────────────────┐
│ Python Web        │◄────► MQTT ◄──►│                     │
│ Dashboard         │     Broker     │        ESP32        │
│ Flask / Paho      │                │                     │
└───────────────────┘                │  Sensors & Security │
                                     │  Control Logic      │
                                     └─────────────────────┘
```

The ESP32 is responsible for local security decisions and hardware control. The Android application and web dashboard provide remote monitoring and send commands through MQTT.

## Hardware Components

| Component | Purpose |
|---|---|
| ESP32 DevKit | Main microcontroller |
| MFRC522 RFID | Access card authentication |
| HC-SR04 | Distance measurement |
| PIR Sensor | Motion detection |
| DHT22 | Temperature and humidity |
| MQ-2 | Gas and smoke detection |
| Servo Motor | Door lock mechanism |
| Buzzer | Audible alarm |
| LED | Visual alarm indication |
| SSD1306 OLED | Local system information display |

## Hardware Pin Configuration

| Component | ESP32 GPIO |
|---|---|
| RFID SCK | GPIO 18 |
| RFID MISO | GPIO 19 |
| RFID MOSI | GPIO 23 |
| RFID SS | GPIO 25 |
| RFID RST | GPIO 26 |
| HC-SR04 TRIG | GPIO 16 |
| HC-SR04 ECHO | GPIO 17 |
| PIR | GPIO 14 |
| Servo | GPIO 13 |
| DHT22 | GPIO 27 |
| MQ-2 Analog Output | GPIO 34 |
| Buzzer | GPIO 4 |
| LED | GPIO 32 |
| OLED SDA | GPIO 21 |
| OLED SCL | GPIO 22 |

**Note:** The HC-SR04 ECHO output should be adapted to the ESP32's 3.3 V GPIO logic level when using physical hardware.

## Security Logic

The ESP32 processes sensor readings and access events locally.

### RFID Authentication

- Authorized card: the security system is disarmed, the alarm is deactivated, and the door is unlocked.
- Unauthorized card: access is denied and a security event is published.

### Intrusion Detection

When the security system is armed, detected motion triggers the alarm.

### Gas Detection

When the MQ-2 reading reaches the configured threshold, the system activates the alarm and publishes an event.

### Door Lock

The servo motor controls the door lock. The door automatically returns to the locked position after the configured unlock duration.

### Alarm System

The buzzer and LED provide audible and visual indications. The alarm also automatically deactivates after its configured duration.

## MQTT Communication

The project uses MQTT for communication between the ESP32, Android application, and Python dashboard.

### Topic Structure

All MQTT topics use the following namespace:

| Topic | Purpose |
|---|---|
| `building/security/telemetry` | Sensor readings |
| `building/security/events` | Security and system events |
| `building/security/commands` | Remote control commands |
| `building/security/state` | Device state information |

### Supported Commands

| Command | Action |
|---|---|
| `ARM` | Arm the security system |
| `DISARM` | Disarm the security system |
| `UNLOCK` | Unlock the door |
| `LOCK` | Lock the door |

### Communication Flow

- ESP32 publishes sensor telemetry and security events.
- Android application subscribes to relevant topics and publishes commands.
- Python dashboard receives system information and provides remote controls.
- ESP32 processes incoming commands and updates its hardware state.

## Software and Technologies

### Embedded Firmware
- C++
- Arduino Framework
- PlatformIO
- ESP32
- Wokwi
- PubSubClient
- MFRC522
- DHT Sensor Library
- ESP32Servo
- Adafruit GFX
- Adafruit SSD1306

### Android Application
- Kotlin
- Android Studio
- Jetpack Compose
- Material 3
- MQTT communication
- Gradle Kotlin DSL

### Web Dashboard
- Python
- Flask
- Paho MQTT
- HTML
- CSS
- JavaScript

### Communication
- MQTT
- Wi-Fi
- JSON

## Repository Structure

```text
Project Work/
│
├── ESP32 Project/
│   ├── include/
│   │   ├── secrets.h
│   │   └── secrets.example.h
│   ├── src/
│   │   └── main.cpp
│   ├── platformio.ini
│   └── diagram.json
│
├── Android Application/
│   └── SmartBuildingSecurityControl/
│       ├── app/
│       ├── gradle/
│       ├── build.gradle.kts
│       ├── settings.gradle.kts
│       └── local.properties
│
├── PC Web Dashboard/
│   └── dashboard/
│       ├── app.py
│       ├── config.py
│       ├── config.example.py
│       ├── requirements.txt
│       ├── templates/
│       └── static/
│
├── .gitignore
├── LICENSE
└── README.md
```

*The structure above illustrates the main project components. Some generated files and additional source files may be omitted.*

## Getting Started

### 1. ESP32 Firmware

Requirements:
- Visual Studio Code
- PlatformIO IDE extension
- ESP32 development environment

Steps:

1. Open the `ESP32 Project` directory in Visual Studio Code.
2. Install the required PlatformIO libraries.
3. Create your local `include/secrets.h` file using `secrets.example.h` as a reference.
4. Configure your Wi-Fi and MQTT connection parameters.
5. Build and upload the firmware, or run the Wokwi simulation if configured.

### 2. Android Application

Requirements:
- Android Studio
- Android SDK
- JDK compatible with the project's Gradle configuration

Steps:

1. Open the `SmartBuildingSecurityControl` project in Android Studio.
2. Create or update `local.properties` in the Android project root.
3. Add your MQTT configuration:

```properties
MQTT_BROKER=YOUR_MQTT_BROKER
MQTT_PORT=YOUR_MQTT_PORT
MQTT_USERNAME=YOUR_MQTT_USERNAME
MQTT_PASSWORD=YOUR_MQTT_PASSWORD
```

4. Synchronize the project with Gradle.
5. Build and run the application on an Android device or emulator.

### 3. Python Web Dashboard

Requirements:
- Python 3
- pip

Steps:

1. Open the `PC Web Dashboard/dashboard` directory.
2. Create a local `config.py` using `config.example.py` as a reference.
3. Configure the MQTT connection parameters and Flask settings.
4. Install the dependencies:

```bash
pip install -r requirements.txt
```

5. Start the dashboard:

```bash
python app.py
```

6. Open the dashboard using the local address displayed by Flask.

## Configuration and Security

Sensitive configuration values are intentionally excluded from version control.

The project uses separate local configuration files:

| Component | Local configuration |
|---|---|
| ESP32 | `include/secrets.h` |
| Android | `local.properties` |
| Python Dashboard | `config.py` |

Example configuration files containing placeholders can be committed to the repository to help other developers configure the project.

**Important:** Android `BuildConfig` values are embedded into the compiled APK. Keeping credentials in `local.properties` prevents them from being committed to Git, but does not make them secret from someone who can inspect the APK. For production deployments, a backend service and restricted credentials should be used.

Never commit actual passwords, access tokens, private keys, or other sensitive credentials.

## Development Environment

The ESP32 firmware can be developed and tested using PlatformIO and Wokwi. The Android application can be tested using an Android device or emulator. The Python dashboard runs independently and can be accessed through a web browser.

All three components must use compatible MQTT connection settings and topic names to communicate correctly.

## License

This project is licensed under the MIT License. See the `LICENSE` file for details.

---

**Smart Building Security System**  
Developed as a university IoT project.
