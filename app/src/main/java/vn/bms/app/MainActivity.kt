package vn.bms.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import vn.bms.app.ble.Link
import vn.bms.app.ui.AppTheme
import vn.bms.app.ui.C
import vn.bms.app.ui.CellsScreen
import vn.bms.app.ui.ConnectScreen
import vn.bms.app.ui.DeviceScreen
import vn.bms.app.ui.OverviewScreen
import vn.bms.app.ui.SettingsScreen
import vn.bms.app.ui.ToolsScreen

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AppTheme { Root(vm) } }
    }
}

private fun neededPermissions(): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
    val p = mutableListOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
    p.toTypedArray()
} else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

@Composable
private fun Root(vm: AppViewModel) {
    val s by vm.ui.collectAsState()
    val link by vm.link.collectAsState()
    val ctx = LocalContext.current
    var granted by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.filterKeys { it != Manifest.permission.POST_NOTIFICATIONS }.values.all { it }
        if (!granted) vm.say(vm.t("App cần quyền Bluetooth để kết nối BMS", "Bluetooth permission is needed"))
    }
    LaunchedEffect(Unit) { perm.launch(neededPermissions()) }
    LaunchedEffect(granted) {
        val first = s.savedPacks.firstOrNull()
        if (granted && s.autoConnect && first != null && link == Link.IDLE) vm.connect(first.address, first.name)
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(vm.exportJson().toByteArray()) }
            .also { vm.say(vm.t("Đã lưu file cấu hình", "Settings file saved")) }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ctx.contentResolver.openInputStream(uri)?.use { vm.importJson(it.readBytes().decodeToString()) }
    }

    val snack = remember { SnackbarHostState() }
    LaunchedEffect(s.message) { s.message?.let { snack.showSnackbar(it); vm.say(null) } }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var tools by rememberSaveable { mutableStateOf(false) }
    val connected = link == Link.CONNECTED || (link == Link.LOST && s.info != null)
    BackHandler(enabled = tools) { tools = false }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            if (connected) NavigationBar(containerColor = Color.White) {
                val items = listOf(
                    Triple(vm.t("Tổng quan", "Overview"), Icons.Filled.Home, 0),
                    Triple(vm.t("Cell", "Cells"), Icons.Filled.List, 1),
                    Triple(vm.t("Cài đặt", "Settings"), Icons.Filled.Settings, 2),
                    Triple(vm.t("Thiết bị", "Device"), Icons.Filled.Info, 3),
                )
                items.forEach { (label, icon, i) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i; tools = false },
                        icon = { Icon(icon, contentDescription = label) }, label = { Text(label) })
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(C.ground)) {
            if (!connected) ConnectScreen(vm)
            else when {
                tab == 2 && tools -> ToolsScreen(vm) { tools = false }
                tab == 0 -> OverviewScreen(vm)
                tab == 1 -> CellsScreen(vm)
                tab == 2 -> SettingsScreen(vm, onExport = { exporter.launch("bms-${s.info?.cellCount ?: 0}S-config.json") },
                    onImport = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }, onTools = { tools = true })
                else -> DeviceScreen(vm)
            }
            s.busy?.let {
                Column(Modifier.fillMaxWidth().background(C.warnBg).padding(8.dp)) {
                    Text(it, color = C.warnInk)
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
    }
}
