package vn.bms.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.bms.app.AppViewModel
import vn.bms.app.ble.Link
import vn.bms.app.protocol.Protection
import kotlin.math.abs

@Composable
fun ConnectScreen(vm: AppViewModel) {
    val s by vm.ui.collectAsState()
    val devices by vm.devices.collectAsState()
    val link by vm.link.collectAsState()
    val vi = s.vi
    Column(Modifier.fillMaxSize().background(C.ground)) {
        Column(Modifier.fillMaxWidth().background(C.green).padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("DPH BMS", color = C.headMuted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                LangToggle(vi) { vm.setVi(it) }
            }
            Text(if (vi) "Kết nối pin" else "Connect battery", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(
                when (link) {
                    Link.SCANNING -> if (vi) "● Đang quét thiết bị…" else "● Scanning…"
                    Link.CONNECTING -> if (vi) "● Đang kết nối…" else "● Connecting…"
                    else -> if (vi) "Bluetooth sẵn sàng" else "Bluetooth ready"
                }, color = C.lime, fontSize = 14.sp)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (s.savedPacks.isNotEmpty()) {
                SectionTitle((if (vi) "Pin đã lưu" else "Saved batteries") + " (${s.savedPacks.size})")
                Card {
                    s.savedPacks.forEachIndexed { i, p ->
                        if (i > 0) Line()
                        DeviceRow(p.name, listOf(p.note, p.address).filter { it.isNotEmpty() }.joinToString(" · "), primary = i == 0,
                            label = if (vi) "Kết nối" else "Connect") { vm.connect(p.address, p.name) }
                    }
                }
            }
            SectionTitle(if (vi) "Thiết bị tìm thấy" else "Devices found")
            Card {
                if (devices.isEmpty()) Small(if (vi) "Chưa thấy thiết bị. Bấm Quét." else "Nothing yet. Press Scan.", Modifier.padding(vertical = 14.dp))
                devices.forEachIndexed { i, d ->
                    if (i > 0) Line()
                    DeviceRow(d.name, "${d.address} · ${d.rssi} dBm", primary = false, label = if (vi) "Kết nối" else "Connect") {
                        vm.connect(d.address, d.name)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Note(if (vi) "Không thấy pin? Ngắt app hoặc máy khác đang kết nối BMS. App đọc được mọi mạch JBD từ 3S đến 24S."
                 else "Battery not listed? Disconnect other apps or phones. Works with any JBD board from 3S to 24S.")
        }
        Button(onClick = { if (link == Link.SCANNING) vm.stopScan() else vm.scan() },
            modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp), shape = RoundedCornerShape(12.dp)) {
            Text(if (link == Link.SCANNING) (if (vi) "Dừng quét" else "Stop") else (if (vi) "Quét" else "Scan"), fontSize = 16.sp)
        }
    }
}

@Composable
fun LangToggle(vi: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))) {
        listOf(true to "VI", false to "EN").forEach { (v, t) ->
            TextButton(onClick = { onChange(v) },
                modifier = Modifier.background(if (vi == v) C.lime else Color.Transparent, RoundedCornerShape(7.dp))) {
                Text(t, color = if (vi == v) C.green else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
    }

@Composable
private fun DeviceRow(name: String, sub: String, primary: Boolean, label: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Small(sub)
        }
        Button(onClick = onClick, shape = RoundedCornerShape(10.dp),
            colors = if (primary) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(containerColor = C.soft, contentColor = C.green)) {
            Text(label)
        }
    }

@Composable
fun OverviewScreen(vm: AppViewModel) {
    val s by vm.ui.collectAsState()
    val vi = s.vi
    val info = s.info
    var ask by remember { mutableStateOf<Pair<Boolean, Boolean>?>(null) }
    var askBal by remember { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(C.green).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(s.connectedName, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (info == null) (if (vi) "Đang đọc…" else "Reading…") else (if (vi) "● Đã kết nối" else "● Connected"),
                        color = C.lime, fontSize = 12.sp)
                }
                if (info != null) Chip("${info.cellCount}S")
            }
            Spacer(Modifier.height(14.dp))
            val soc = info?.soc ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(72.dp).border(3.dp, C.lime, RoundedCornerShape(12.dp)).padding(5.dp)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(soc.coerceIn(0, 100) / 100f)
                        .background(if (soc < 20) C.hi else C.lime, RoundedCornerShape(7.dp)))
                }
                Box(Modifier.width(8.dp).height(28.dp).background(C.lime, RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)))
                Spacer(Modifier.width(14.dp))
                Text(if (info == null) "--%" else "$soc%", color = C.lime, fontSize = 52.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(10.dp))
            Text(stateLine(vi, info?.current, info?.remainAh, info?.fullAh), color = C.headMuted, fontSize = 14.sp)
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val cells = s.cells
            val delta = if (cells.isEmpty()) "--" else "${cells.max() - cells.min()} mV"
            Row(horizontalArrangement = gap8) {
                Metric(if (vi) "Điện áp" else "Voltage", info?.let { "%.2f V".format(it.voltage) } ?: "--", Modifier.weight(1f))
                Metric(if (vi) "Dòng điện" else "Current", info?.let { "%.2f A".format(it.current) } ?: "--", Modifier.weight(1f))
                Metric(if (vi) "Công suất" else "Power", info?.let { "%.0f W".format(it.power) } ?: "--", Modifier.weight(1f))
            }
            Row(horizontalArrangement = gap8) {
                Metric(if (vi) "Còn lại" else "Remaining", info?.let { "%.1f Ah".format(it.remainAh) } ?: "--", Modifier.weight(1f))
                Metric(if (vi) "Chu kỳ" else "Cycles", info?.cycles?.toString() ?: "--", Modifier.weight(1f))
                Metric(if (vi) "Lệch cell" else "Cell delta", delta, Modifier.weight(1f))
            }
            if (info != null && info.temps.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    info.temps.forEachIndexed { i, t ->
                        Column {
                            Small((if (vi) "Nhiệt độ " else "Temp ") + (i + 1))
                            Text("%.1f °C".format(t), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Card {
                ToggleRow(if (vi) "Sạc" else "Charge", info?.chargeOn == true,
                    if (info?.chargeOn == true) (if (vi) "MOS sạc đang mở" else "Charge MOS on") else (if (vi) "MOS sạc đang tắt" else "Charge MOS off"),
                    enabled = info != null) { on -> ask = on to (info?.dischargeOn == true) }
                Line()
                ToggleRow(if (vi) "Xả" else "Discharge", info?.dischargeOn == true,
                    if (info?.dischargeOn == true) (if (vi) "MOS xả đang mở" else "Discharge MOS on") else (if (vi) "MOS xả đang tắt" else "Discharge MOS off"),
                    enabled = info != null) { on -> ask = (info?.chargeOn == true) to on }
                Line()
                val nBal = info?.let { inf -> (0 until inf.cellCount).count { inf.balancing(it) } } ?: 0
                ToggleRow(if (vi) "Cân bằng" else "Balance", vm.balanceEnabled() ?: true,
                    (if (vi) "$nBal cell đang cân bằng" else "$nBal cells balancing") +
                        if (vm.balanceEnabled() == null) (if (vi) " · đọc thông số để biết trạng thái" else " · read settings for state") else "",
                    enabled = info != null) { on -> askBal = on }
            }
            val prot = Protection.active(info?.protection ?: 0, vi)
            if (prot.isEmpty()) Note(if (vi) "✓ Không có cảnh báo bảo vệ" else "✓ No protection alarm", C.okBg, Color(0xFF1E6B3C))
            else Note((if (vi) "Đang bảo vệ: " else "Protection: ") + prot.joinToString(", "), C.dangerBg, C.danger)
        }
    }
    ask?.let { (chg, dsg) ->
        val turningOff = (!chg && info?.chargeOn == true) || (!dsg && info?.dischargeOn == true)
        Confirm(
            if (vi) "Xác nhận" else "Confirm",
            if (turningOff) (if (vi) "Tắt MOS sẽ ngắt điện ngay. Theo JBD, tắt bằng app sẽ khoá mạch cho tới khi bật lại tại đây." else "Turning a MOS off cuts power now and locks the board until you turn it back on here.")
            else (if (vi) "Bật lại MOS? Tải hoặc bộ sạc sẽ có điện ngay." else "Turn MOS back on? Power returns immediately."),
            if (vi) "Gửi lệnh" else "Send", if (vi) "Huỷ" else "Cancel",
            onOk = { vm.setMos(chg, dsg); ask = null }, onCancel = { ask = null })
    }
    askBal?.let { on ->
        Confirm(if (vi) "Xác nhận" else "Confirm",
            if (on) (if (vi) "Bật chức năng cân bằng (ghi vào BMS)?" else "Enable balancing (writes to the BMS)?")
            else (if (vi) "Tắt chức năng cân bằng (ghi vào BMS)?" else "Disable balancing (writes to the BMS)?"),
            if (vi) "Ghi" else "Write", if (vi) "Huỷ" else "Cancel",
            onOk = { vm.setBalance(on); askBal = null }, onCancel = { askBal = null })
    }
}

private fun stateLine(vi: Boolean, current: Double?, remain: Double?, full: Double?): String {
    if (current == null) return ""
    return when {
        current < -0.05 && remain != null -> {
            val h = remain / abs(current)
            (if (vi) "Đang xả · còn khoảng " else "Discharging · about ") + "%d h %02d min".format(h.toInt(), ((h % 1) * 60).toInt())
        }
        current > 0.05 && remain != null && full != null -> {
            val h = (full - remain).coerceAtLeast(0.0) / current
            (if (vi) "Đang sạc · đầy sau khoảng " else "Charging · full in about ") + "%d h %02d min".format(h.toInt(), ((h % 1) * 60).toInt())
        }
        else -> if (vi) "Đang nghỉ" else "Idle"
    }
}

@Composable
fun CellsScreen(vm: AppViewModel) {
    val s by vm.ui.collectAsState()
    val vi = s.vi
    val cells = s.cells
    val info = s.info
    Column(Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState())) {
        Header(if (vi) "Điện áp cell" else "Cell voltages") { if (info != null) Chip("${info.cellCount}S") }
        if (cells.isEmpty()) { Small(if (vi) "Chưa có dữ liệu" else "No data yet", Modifier.padding(20.dp)); return@Column }
        val mx = cells.max(); val mn = cells.min()
        Row(Modifier.fillMaxWidth().background(C.green).padding(start = 20.dp, end = 20.dp, bottom = 16.dp), horizontalArrangement = gap8) {
            listOf((if (vi) "Cao nhất" else "Max") to "%.3f V".format(mx / 1000.0),
                (if (vi) "Thấp nhất" else "Min") to "%.3f V".format(mn / 1000.0),
                (if (vi) "Chênh lệch" else "Delta") to "${mx - mn} mV",
                (if (vi) "Trung bình" else "Avg") to "%.3f V".format(cells.average() / 1000.0)).forEach { (k, v) ->
                Column(Modifier.weight(1f)) {
                    Text(k, color = C.headMuted, fontSize = 12.sp)
                    Text(v, color = C.lime, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        // Bar scale from the cell type the BMS is set for (full / cut-off voltage when read), else guessed.
        val lo = vm.valueOf("cell_empty").toDoubleOrNull() ?: if (cells.average() > 3600) 3000.0 else 2500.0
        val hi = vm.valueOf("cell_full").toDoubleOrNull()?.let { maxOf(it, lo + 100) } ?: if (cells.average() > 3600) 4200.0 else 3650.0
        Column(Modifier.padding(16.dp), verticalArrangement = gap8) {
            cells.chunked(4).forEachIndexed { row, chunk ->
                Row(horizontalArrangement = gap8) {
                    chunk.forEachIndexed { j, mv ->
                        val i = row * 4 + j
                        val color = when { mx - mn < 3 -> C.ink; mv == mx -> C.hi; mv == mn -> C.lo; else -> C.ink }
                        Column(Modifier.weight(1f).background(Color.White, RoundedCornerShape(10.dp))
                            .border(2.dp, if (color == C.ink) Color.White else color, RoundedCornerShape(10.dp)).padding(8.dp)) {
                            Row {
                                Text("#${i + 1}", color = C.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                if (info?.balancing(i) == true) Text("CB", color = Color(0xFFB86E00), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Text("%.3f".format(mv / 1000.0), color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                            Box(Modifier.fillMaxWidth().height(5.dp).background(C.line, RoundedCornerShape(3.dp))) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(((mv - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f)).background(C.green, RoundedCornerShape(3.dp)))
                            }
                        }
                    }
                    repeat(4 - chunk.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Small(if (vi) "Viền đỏ: cao nhất · Viền xanh: thấp nhất · CB: đang cân bằng" else "Red: highest · Blue: lowest · CB: balancing")
        }
    }
}
