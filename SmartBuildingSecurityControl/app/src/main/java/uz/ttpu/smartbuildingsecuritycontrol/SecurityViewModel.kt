package uz.ttpu.smartbuildingsecuritycontrol

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.eclipse.paho.client.mqttv3.*
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import uz.ttpu.smartbuildingsecuritycontrol.BuildConfig

data class SecurityUiState(
    val mqttConnected: Boolean = false,
    val espOnline: Boolean = false,
    val temperature: Float = 0.0f,
    val humidity: Float = 0.0f,
    val gasLevel: Int = 0,
    val distance: Int = 0,
    val motion: Boolean = false,
    val securityArmed: Boolean = false,
    val alarmActive: Boolean = false,
    val doorUnlocked: Boolean = false,
    val events: List<EventLogItem> = emptyList()
)

data class EventLogItem(
    val id: String = UUID.randomUUID().toString(),
    val event: String,
    val timestamp: String,
    val isAlert: Boolean
)

class SecurityViewModel(application: Application) : AndroidViewModel(application) {

    // ==================== НАСТРОЙКИ УНИВЕРСИТЕТСКОГО БРОКЕРА ====================
    private val brokerUrl = "tcp://${BuildConfig.MQTT_BROKER}:${BuildConfig.MQTT_PORT}" // Замените на ваш брокер
    private val username = BuildConfig.MQTT_USERNAME                             // Логин MQTT (если есть)
    private val password = BuildConfig.MQTT_PASSWORD                              // Пароль MQTT (если есть)
    private val baseTopic = "ttpu/building/security"

    private val topicTelemetry = "$baseTopic/telemetry"
    private val topicEvents = "$baseTopic/events"
    private val topicCommands = "$baseTopic/commands"
    private val topicState = "$baseTopic/state"
    // ===========================================================================

    private val _uiState = MutableStateFlow(SecurityUiState())
    val uiState: StateFlow<SecurityUiState> = _uiState.asStateFlow()

    private var mqttClient: MqttAsyncClient? = null
    private var lastPacketTime = 0L

    init {
        createNotificationChannel()
        connectMqtt()
        startWatchdog()
    }

    private fun connectMqtt() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val clientId = "Android_Sec_${UUID.randomUUID().toString().take(8)}"
                val client = MqttAsyncClient(brokerUrl, clientId, MemoryPersistence())
                mqttClient = client

                val options = MqttConnectOptions().apply {
                    isAutomaticReconnect = true
                    isCleanSession = true
                    connectionTimeout = 10
                    keepAliveInterval = 15
                    if (username.isNotEmpty()) {
                        userName = username
                        password = this@SecurityViewModel.password.toCharArray()
                    }
                }

                client.setCallback(object : MqttCallbackExtended {
                    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                        _uiState.update { it.copy(mqttConnected = true) }
                        client.subscribe(arrayOf(topicTelemetry, topicEvents, topicState), intArrayOf(0, 1, 1))
                    }

                    override fun connectionLost(cause: Throwable?) {
                        _uiState.update { it.copy(mqttConnected = false) }
                    }

                    override fun messageArrived(topic: String, message: MqttMessage) {
                        val payload = String(message.payload, Charsets.UTF_8).trim()
                        handleIncomingMessage(topic, payload)
                    }

                    override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                })

                client.connect(options)
            } catch (e: Exception) {
                addEvent("mqtt_connect_error", isAlert = true)
            }
        }
    }

    private fun handleIncomingMessage(topic: String, payload: String) {
        when (topic) {
            topicState -> {
                val online = payload.equals("online", ignoreCase = true) || payload == "1"
                if (online) lastPacketTime = System.currentTimeMillis()
                _uiState.update { it.copy(espOnline = online) }
                addEvent(if (online) "device_online" else "device_offline", isAlert = !online)
            }

            topicTelemetry -> {
                try {
                    val json = JSONObject(payload)
                    lastPacketTime = System.currentTimeMillis()
                    _uiState.update {
                        it.copy(
                            espOnline = true,
                            temperature = json.optDouble("temperature", 0.0).toFloat(),
                            humidity = json.optDouble("humidity", 0.0).toFloat(),
                            gasLevel = json.optInt("gas_level", 0),
                            distance = json.optInt("distance", 0),
                            motion = json.optBoolean("motion", false),
                            securityArmed = json.optBoolean("security_armed", false),
                            alarmActive = json.optBoolean("alarm_active", false),
                            doorUnlocked = json.optBoolean("door_unlocked", false)
                        )
                    }
                } catch (_: Exception) {}
            }

            topicEvents -> {
                try {
                    val json = JSONObject(payload)
                    val eventName = json.optString("event", "unknown_event")
                    val isAlert = eventName.contains("alarm", true) ||
                            eventName.contains("unauthorized", true) ||
                            eventName.contains("exceeded", true) ||
                            eventName.contains("motion", true)

                    addEvent(eventName, isAlert)
                    if (isAlert) {
                        showAlarmNotification(eventName)
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun sendCommand(command: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val client = mqttClient ?: return@launch
                if (client.isConnected) {
                    val msg = MqttMessage(command.toByteArray(Charsets.UTF_8)).apply { qos = 1 }
                    client.publish(topicCommands, msg)
                    addEvent("mobile_cmd_${command.lowercase()}", isAlert = false)
                }
            } catch (_: Exception) {}
        }
    }

    private fun startWatchdog() {
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                delay(1500)
                if (_uiState.value.espOnline && lastPacketTime > 0) {
                    if (System.currentTimeMillis() - lastPacketTime > 5500) {
                        _uiState.update { it.copy(espOnline = false) }
                        addEvent("device_offline_timeout", isAlert = true)
                    }
                }
            }
        }
    }

    private fun addEvent(name: String, isAlert: Boolean) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val item = EventLogItem(event = name, timestamp = time, isAlert = isAlert)
        _uiState.update { state ->
            state.copy(events = (listOf(item) + state.events).take(100))
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "security_alerts",
                "Security Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Critical alerts from Smart Building ESP32"
            }
            val manager = getApplication<Application>().getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun showAlarmNotification(eventName: String) {
        val context = getApplication<Application>()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(context, "security_alerts")
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SMART BUILDING ALARM")
            .setContentText("Security trigger: $eventName")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    override fun onCleared() {
        super.onCleared()
        try {
            mqttClient?.disconnect()
        } catch (_: Exception) {}
    }
}