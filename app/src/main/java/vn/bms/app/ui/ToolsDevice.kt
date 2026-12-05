package vn.bms.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.bms.app.AppViewModel
import vn.bms.app.protocol.ErrorCounts

@Composable
fun ToolsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.ui.collectAsState()
    val vi = s.vi
    val n = s.info?.cellCount ?: s.cells.size
    val cellIn = remember(n) { mutableStateListOf(*Array(n) { "" }) }
    val tempIn = remember { mutableStateListOf("", "", "", "", "", "", "", "") }
    var chgIn by remember { mutableStateOf("") }
    var dsgIn by remember { mutableStateOf("") }
    var capIn by remember { mutableStateOf("") }
    var ask by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    fun confirm(text: String, action: () -> Unit) { ask = text to action }

    Column(Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(C.green).padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 18.dp)) {
            TextButton(onClick = onBack) { Text(if (vi) "‹ Cài đặt" else "‹ Settings", color = C.headMuted) }
            Text(if (vi) "Hiệu chuẩn và điều khiển" else "Calibration & control", color = Color.White, fontSize = 24.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionTitle(if (vi) "Hiệu chuẩn điện áp cell" else "Cell voltage calibration") { ExperimentalTag(vi) }
            Card {
                Small(if (vi) "Nhập điện áp đo bằng đồng hồ (mV). Ô trống hoặc 0 sẽ bỏ qua. Nhập 1 để trả về chưa hiệu chuẩn."
                      else "Enter measured voltage (mV). Empty or 0 is skipped. Enter 1 to reset to uncalibrated.", Modifier.padding(vertical = 8.dp))
                (0 until n).chunked(4).forEach { row ->
                    Row(horizontalArrangement = gap8, modifier = Modifier.padding(bottom = 6.dp)) {
                        row.forEach { i ->
                            Column(Modifier.weight(1f)) {
                                Small("${i + 1} · ${s.cells.getOrNull(i) ?: "--"}")
                                NumField(cellIn[i]) { cellIn[i] = it }
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Action(if (vi) "Hiệu chuẩn điện áp" else "Calibrate voltage") {
                    val m = cellIn.mapIndexedNotNull { i, t -> t.toIntOrNull()?.takeIf { it > 0 }?.let { i to it } }.toMap()
                    if (m.isNotEmpty()) confirm(if (vi) "Gửi hiệu chuẩn cho ${m.size} cell?" else "Calibrate ${m.size} cells?") { vm.calibrateCells(m) }
                }
            }

            SectionTitle(if (vi) "Hiệu chuẩn nhiệt độ" else "Temperature calibration") { ExperimentalTag(vi) }
            Card {
                val temps = s.info?.temps ?: emptyList()
                Row(horizontalArrangement = gap8, modifier = Modifier.padding(vertical = 8.dp)) {
                    temps.take(4).forEachIndexed { i, t ->
                        Column(Modifier.weight(1f)) {
                            Small("NTC ${i + 1} · %.1f".format(t))
                            NumField(tempIn[i]) { tempIn[i] = it }
                        }
                    }
                }
                Action(if (vi) "Hiệu chuẩn nhiệt độ" else "Calibrate temperature") {
                    val m = tempIn.mapIndexedNotNull { i, t -> t.replace(',', '.').toDoubleOrNull()?.let { i to it } }.toMap()
                    if (m.isNotEmpty()) confirm(if (vi) "Gửi hiệu chuẩn nhiệt độ?" else "Send temperature calibration?") { vm.calibrateTemps(m) }
                }
            }

            SectionTitle(if (vi) "Hiệu chuẩn dòng điện" else "Current calibration") { ExperimentalTag(vi) }
            Card {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (vi) "Về 0 A" else "Zero current", fontSize = 14.sp)
                        Small(if (vi) "Chỉ làm khi không sạc, không xả" else "Only with no charge or discharge")
                    }
                    SoftButton(if (vi) "Về 0" else "Zero") { confirm(if (vi) "Đưa dòng về 0?" else "Zero the current?") { vm.calibrateCurrent(0xAD, 0) } }
                }
                Line()
                CalRow(if (vi) "Dòng sạc thực tế (mA)" else "Real charge current (mA)", (if (vi) "Đang đọc " else "Reading ") + "%.2f A".format(s.info?.current ?: 0.0), chgIn, { chgIn = it }) {
                    chgIn.toIntOrNull()?.let { v -> confirm(if (vi) "Hiệu chuẩn dòng sạc = $v mA?" else "Charge current = $v mA?") { vm.calibrateCurrent(0xAE, v) } }
                }
                Line()
                CalRow(if (vi) "Dòng xả thực tế (mA)" else "Real discharge current (mA)", if (vi) "Không cần dấu trừ" else "No minus sign", dsgIn, { dsgIn = it }) {
                    dsgIn.toIntOrNull()?.let { v -> confirm(if (vi) "Hiệu chuẩn dòng xả = $v mA?" else "Discharge current = $v mA?") { vm.calibrateCurrent(0xAF, v) } }
                }
            }

            SectionTitle(if (vi) "Điều khiển MOS" else "MOS control")
            Card {
                val info = s.info
                ToggleRow(if (vi) "Tắt MOS sạc (CHG_OFF)" else "Charge MOS off (CHG_OFF)", info?.chargeOn == false, enabled = info != null) { off ->
                    confirm(if (vi) "Gửi lệnh MOS sạc?" else "Send charge MOS command?") { vm.setMos(!off, info?.dischargeOn == true) }
                }
                Line()
                ToggleRow(if (vi) "Tắt MOS xả (DSG_OFF)" else "Discharge MOS off (DSG_OFF)", info?.dischargeOn == false, enabled = info != null) { off ->
                    confirm(if (vi) "Gửi lệnh MOS xả? Tải sẽ mất điện nếu tắt." else "Send discharge MOS command? The load loses power if off.") { vm.setMos(info?.chargeOn == true, !off) }
                }
                Small(if (vi) "Tắt MOS bằng app sẽ khoá mạch. Muốn mở lại phải bật lại tại đây." else "Turning MOS off from the app locks the board until turned on here.",
                    Modifier.padding(bottom = 10.dp))
            }

            SectionTitle(if (vi) "Điều khiển cân bằng" else "Balance control")
            Card {
                ToggleRow(if (vi) "Bật cân bằng" else "Balancing enabled", vm.balanceEnabled() ?: false, enabled = s.info != null) { on ->
                    confirm(if (vi) "Ghi trạng thái cân bằng vào BMS?" else "Write balance state to the BMS?") { vm.setBalance(on) }
                }
                Small(if (vi) "Cân bằng cell lẻ, cell chẵn và cân bằng cưỡng bức của JBDTools chưa có tài liệu mã lệnh công khai. Sẽ bổ sung sau khi thử trên mạch JBD."
                      else "Odd, even and forced balancing have no public command codes yet. To be added after testing on a JBD board.", Modifier.padding(bottom = 10.dp))
            }

            SectionTitle(if (vi) "Chức năng khác" else "Other functions")
            Card {
                CalRow(if (vi) "Sửa dung lượng còn lại (Ah)" else "Set remaining capacity (Ah)", if (vi) "Thử nghiệm" else "Experimental", capIn, { capIn = it }) {
                    capIn.replace(',', '.').toDoubleOrNull()?.let { v -> confirm(if (vi) "Đặt dung lượng còn lại = $v Ah?" else "Set remaining = $v Ah?") { vm.setRemainingCapacity(v) } }
                }
                Line()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (vi) "Khởi động lại BMS" else "Reset BMS", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    SoftButton("Reset") { confirm(if (vi) "Khởi động lại BMS? Mất kết nối vài giây." else "Reset the BMS? The link drops for a few seconds.") { vm.resetBms() } }
                }
                Line()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (vi) "Xoá lịch sử bảo vệ" else "Clear protection history", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    SoftButton(if (vi) "Xoá" else "Clear", danger = true) { confirm(if (vi) "Xoá toàn bộ bộ đếm bảo vệ?" else "Clear all protection counters?") { vm.clearRecords() } }
                }
                Small(if (vi) "Ngủ đông và khôi phục thông số gốc chưa có vì JBD chưa công bố mã lệnh (JBD ghi chú khôi phục gốc là chưa dùng)."
                      else "Hibernate and factory restore are not included: JBD has not published those codes.", Modifier.padding(bottom = 10.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    ask?.let { (text, action) ->
        Confirm(if (vi) "Xác nhận" else "Confirm", text, if (vi) "Gửi" else "Send", if (vi) "Huỷ" else "Cancel",
            onOk = { ask = null; action() }, onCancel = { ask = null })
    }
}

@Composable
private fun NumField(value: String, onChange: (String) -> Unit) =
    OutlinedTextField(value = value, onValueChange = onChange, singleLine = true,
        textStyle = TextStyle(fontSize = 14.sp), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth())

@Composable
private fun Action(text: String, onClick: () -> Unit) =
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(46.dp), shape = RoundedCornerShape(10.dp)) { Text(text) }

@Composable
private fun SoftButton(text: String, danger: Boolean = false, onClick: () -> Unit) =
    Button(onClick = onClick, shape = RoundedCornerShape(8.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (danger) C.dangerBg else C.soft, contentColor = if (danger) C.danger else C.green)) { Text(text) }

@Composable
private fun CalRow(label: String, sub: String, value: String, onChange: (String) -> Unit, onSend: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(label, fontSize = 14.sp); Small(sub) }
        OutlinedTextField(value = value, onValueChange = onChange, singleLine = true, textStyle = TextStyle(fontSize = 14.sp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.width(100.dp))
        Spacer(Modifier.width(8.dp))
        SoftButton("OK", onClick = onSend)
    }

@Composable
fun DeviceScreen(vm: AppViewModel) {
    val s by vm.ui.collectAsState()
    val vi = s.vi
    var pw by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(C.ground).verticalScroll(rememberScrollState())) {
        Header(if (vi) "Thiết bị" else "Device", if (vi) "Thông tin BMS và tuỳ chọn của app" else "BMS info and app options")
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionTitle(if (vi) "Thông tin BMS" else "BMS information")
            Card {
                val info = s.info
                listOf(
                    (if (vi) "Phần cứng" else "Hardware") to s.hwName.ifEmpty { "--" },
                    (if (vi) "Hồ sơ mạch" else "Board profile") to (if (vi) s.profile.nameVi else s.profile.nameEn),
                    (if (vi) "Phiên bản firmware" else "Firmware") to (info?.swVersion ?: "--"),
                    (if (vi) "Ngày sản xuất" else "Production date") to (info?.mfgDate ?: "--"),
                    (if (vi) "Số cell" else "Cells") to (info?.cellCount?.toString() ?: "--"),
                    (if (vi) "Địa chỉ" else "Address") to s.connectedAddress,
                    (if (vi) "Chu kỳ sạc" else "Cycles") to (info?.cycles?.toString() ?: "--"),
                ).forEachIndexed { i, (k, v) ->
                    if (i > 0) Line()
                    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp)) {
                        Text(k, color = C.muted, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        Text(v, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            SectionTitle(if (vi) "Bluetooth" else "Bluetooth")
            Card {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (vi) "Mật khẩu BMS" else "BMS password", fontSize = 14.sp)
                        Small(if (vi) "Chỉ cần khi BMS có đặt mật khẩu" else "Only if the BMS has a password")
                    }
                    OutlinedTextField(pw, { pw = it }, singleLine = true, modifier = Modifier.width(110.dp))
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { if (pw.isNotEmpty()) vm.sendPassword(pw) }, shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = C.soft, contentColor = C.green)) { Text(if (vi) "Gửi" else "Send") }
                }
                Line()
                ToggleRow(if (vi) "Tự kết nối khi mở app" else "Auto-connect on start", s.autoConnect) { vm.setAuto(it) }
            }

            SectionTitle(if (vi) "Lịch sử bảo vệ" else "Protection history")
            Card {
                val counts = s.errorCounts
                if (counts == null) Small(if (vi) "Bấm Đọc thông số ở trang Cài đặt để lấy số lần bảo vệ." else "Press Read in Settings to load the counters.", Modifier.padding(vertical = 12.dp))
                else counts.chunked(3).forEachIndexed { r, row ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        row.forEachIndexed { j, c ->
                            Column(Modifier.weight(1f)) {
                                Text("$c", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = if (c > 0) C.danger else C.ink)
                                Small((if (vi) ErrorCounts.vi else ErrorCounts.en)[r * 3 + j])
                            }
                        }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }

            SectionTitle(if (vi) "Ứng dụng" else "App")
            Card {
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ngôn ngữ / Language", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    listOf(true to "Tiếng Việt", false to "English").forEach { (v, t) ->
                        Button(onClick = { vm.setVi(v) }, shape = RoundedCornerShape(8.dp), modifier = Modifier.padding(start = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (s.vi == v) C.green else C.soft, contentColor = if (s.vi == v) Color.White else C.green)) { Text(t) }
                    }
                }
                Line()
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (vi) "Cập nhật số liệu mỗi" else "Refresh every", fontSize = 14.sp, modifier = Modifier.weight(1f))
                    listOf(1000L, 2000L, 5000L).forEach { ms ->
                        Button(onClick = { vm.setPoll(ms) }, shape = RoundedCornerShape(8.dp), modifier = Modifier.padding(start = 6.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = if (s.pollMs == ms) C.green else C.soft, contentColor = if (s.pollMs == ms) Color.White else C.green)) { Text("${ms / 1000}s") }
                    }
                }
                Line()
                ToggleRow(if (vi) "Thông báo khi có cảnh báo" else "Notify on alarms", s.notify, if (vi) "Khi app đang mở" else "While the app is open") { vm.setNotify(it) }
            }

            SectionTitle(if (vi) "Nhật ký giao tiếp" else "Communication log")
            Card {
                TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) (if (vi) "Ẩn" else "Hide") else (if (vi) "Hiện ${s.logs.size} dòng" else "Show ${s.logs.size} lines")) }
                if (showLog) Text(s.logs.takeLast(60).joinToString("\n"), fontFamily = FontFamily.Monospace, fontSize = 11.sp, modifier = Modifier.padding(bottom = 10.dp))
            }

            Spacer(Modifier.height(18.dp))
            Button(onClick = { vm.disconnect() }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = C.dangerBg, contentColor = C.danger)) {
                Text(if (vi) "Ngắt kết nối" else "Disconnect", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
