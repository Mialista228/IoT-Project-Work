package uz.ttpu.smartbuildingsecuritycontrol

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import uz.ttpu.smartbuildingsecuritycontrol.ui.theme.SmartBuildingTheme
import uz.ttpu.smartbuildingsecuritycontrol.ui.theme.StatusAmber
import uz.ttpu.smartbuildingsecuritycontrol.ui.theme.StatusGreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var isDarkTheme by rememberSaveable { mutableStateOf(true) }

            SmartBuildingTheme(darkTheme = isDarkTheme) {
                SecurityDashboardApp(
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = { isDarkTheme = !isDarkTheme }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SecurityDashboardApp(
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    vm: SecurityViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    // Запрос разрешения на push-уведомления для Android 13+
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "SMART BUILDING ",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "// SECURITY",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                actions = {
                    StatusBadge(
                        text = if (state.espOnline) "ESP32: ON" else "ESP32: OFF",
                        isPositive = state.espOnline
                    )
                    Spacer(Modifier.width(8.dp))
                    IconButton(onClick = onToggleTheme) {
                        Icon(
                            imageVector = if (isDarkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                            contentDescription = "Toggle Theme"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Shield, contentDescription = "Overview") },
                    label = { Text("Overview") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.Sensors, contentDescription = "Sensors") },
                    label = { Text("Sensors") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.History, contentDescription = "Event Log") },
                    label = { Text("Logs (${state.events.size})") }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            // Баннер тревоги
            AnimatedVisibility(visible = state.alarmActive) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "ALARM ACTIVE — CHECK THE PREMISES IMMEDIATELY",
                        modifier = Modifier.padding(14.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            when (selectedTab) {
                0 -> OverviewTab(state = state, onCommand = vm::sendCommand)
                1 -> SensorsTab(state = state, onCommand = vm::sendCommand)
                2 -> EventLogTab(events = state.events)
            }
        }
    }
}

@Composable
fun OverviewTab(state: SecurityUiState, onCommand: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionHeader(eyebrow = "01 / SYSTEM SUMMARY", title = "Security Overview")

        // Карточка состояний подсистем
        DashboardCard(title = "01 // SUBSYSTEM STATES") {
            StatusRow(
                label = "Security Mode",
                value = if (state.securityArmed) "ARMED" else "DISARMED",
                valueColor = if (state.securityArmed) StatusGreen else StatusAmber
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            StatusRow(
                label = "Door Lock (Servo)",
                value = if (state.doorUnlocked) "UNLOCKED" else "LOCKED",
                valueColor = if (state.doorUnlocked) MaterialTheme.colorScheme.primary else StatusGreen
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            StatusRow(
                label = "Alarm Siren & LED",
                value = if (state.alarmActive) "ACTIVE" else "OFF",
                valueColor = if (state.alarmActive) MaterialTheme.colorScheme.primary else StatusGreen
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            StatusRow(
                label = "Motion Sensor (PIR)",
                value = if (state.motion) "DETECTED" else "NONE",
                valueColor = if (state.motion) MaterialTheme.colorScheme.primary else StatusGreen
            )
        }

        // Карточка быстрого управления
        DashboardCard(title = "02 // QUICK CONTROLS") {
            ControlButtonsGrid(onCommand = onCommand)
        }

        // Краткая сводка по датчикам
        DashboardCard(title = "03 // ENVIRONMENT SNAPSHOT") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MiniMetric("TEMP", "${"%.1f".format(state.temperature)} °C")
                MiniMetric("HUM", "${"%.1f".format(state.humidity)} %")
                MiniMetric("GAS", "${state.gasLevel}")
                MiniMetric("DIST", "${state.distance} cm")
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun SensorsTab(state: SecurityUiState, onCommand: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionHeader(eyebrow = "02 / HARDWARE TELEMETRY", title = "Sensors & Controls")

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "TEMPERATURE",
                value = "${"%.1f".format(state.temperature)} °C"
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "HUMIDITY",
                value = "${"%.1f".format(state.humidity)} %"
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "GAS LEVEL (MQ-2)",
                value = "${state.gasLevel}",
                accentValue = state.gasLevel >= 2000
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "DISTANCE (HC-SR04)",
                value = "${state.distance} cm"
            )
        }

        DashboardCard(title = "04 // REMOTE ACTUATOR COMMANDS") {
            ControlButtonsGrid(onCommand = onCommand)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun EventLogTab(events: List<EventLogItem>) {
    Column(modifier = Modifier.fillMaxSize()) {
        SectionHeader(eyebrow = "03 / AUDIT TRAIL", title = "Event Log")
        Spacer(Modifier.height(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(events, key = { it.id }) { item ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (item.isAlert) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outline
                    ),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = item.event,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (item.isAlert) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = item.timestamp,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

// ==================== Вспомогательные UI-компоненты ====================

@Composable
fun SectionHeader(eyebrow: String, title: String) {
    Column(modifier = Modifier.padding(top = 8.dp)) {
        Text(
            text = eyebrow,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = title,
            style = MaterialTheme.typography.headlineLarge
        )
    }
}

@Composable
fun DashboardCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                content()
            }
        )
    }
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accentValue: Boolean = false
) {
    Surface(
        modifier = modifier,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shape = RoundedCornerShape(6.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = if (accentValue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun MiniMetric(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun StatusRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text = value, style = MaterialTheme.typography.labelLarge, color = valueColor)
    }
}

@Composable
fun StatusBadge(text: String, isPositive: Boolean) {
    val color = if (isPositive) StatusGreen else MaterialTheme.colorScheme.primary
    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(4.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun ControlButtonsGrid(onCommand: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onCommand("ARM") },
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("ARM SYSTEM", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { onCommand("DISARM") },
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(4.dp),
                border = BorderStroke(1.dp, StatusGreen)
            ) {
                Text("DISARM", color = StatusGreen, style = MaterialTheme.typography.labelLarge)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { onCommand("UNLOCK") },
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text("UNLOCK DOOR", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { onCommand("LOCK") },
                modifier = Modifier.weight(1f).height(46.dp),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text("LOCK DOOR", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}