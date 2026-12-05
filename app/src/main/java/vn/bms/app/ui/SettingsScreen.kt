package vn.bms.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.bms.app.AppViewModel
import vn.bms.app.protocol.Group
import vn.bms.app.protocol.Kind
import vn.bms.app.protocol.Param
import vn.bms.app.protocol.Params

@Composable
fun SettingsScreen(vm: AppViewModel, onExport: () -> Unit, onImport: () -> Unit, onTools: () -> Unit) {
    val s by vm.ui.collectAsState()
    val vi = s.vi
    var group by remember { mutableStateOf(Group.BASIC) }
    var confirmWrite by remember { mutableStateOf(false) }
    var confirmUnlock by remember { mutableStateOf(false) }
    val hasData = s.raw.isNotEmpty()

    Column(Modifier.fillMaxSize().background(C.ground)) {
        Column(Modifier.fillMaxWidth().background(C.green).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (vi) "Cài đặt BMS" else "BMS settings", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                s.info?.let { Chip("${it.cellCount}S") }
            }
            Row(horizontalArrangement = gap8) {
                HeadButton(if (vi) "Đọc thông số" else "Read", Modifier.weight(1f)) { vm.readParams() }
                Button(onClick = { if (vm.problems().isEmpty()) confirmWrite = true else vm.say(vm.problems().first()) },
                    enabled = s.edits.isNotEmpty(), modifier = Modifier.weight(1f).height(44.dp), shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.lime, contentColor = C.green)) {
                    Text((if (vi) "Ghi thông số" else "Write") + " (${s.edits.size})", fontWeight = FontWeight.Bold)
                }
            }
            Row(horizontalArrangement = gap8) {
                HeadButton(if (vi) "Xuất ra file" else "Export", Modifier.weight(1f), enabled = hasData) { onExport() }
                HeadButton(if (vi) "Nhập từ file" else "Import", Modifier.weight(1f), enabled = hasData) { onImport() }
            }
            Text(
                if (!hasData) (if (vi) "Bấm Đọc thông số để lấy cài đặt từ BMS" else "Press Read to load the BMS settings")
                else (if (vi) "Đã đọc lúc ${s.readAt} · ${s.edits.size} thay đổi chưa ghi" else "Read at ${s.readAt} · ${s.edits.size} unsaved"),
                color = C.headMuted, fontSize = 13.sp)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp), horizontalArrangement = gap8) {
            Group.values().forEach { g ->
                FilterChip(selected = group == g, onClick = { group = g }, label = { Text(if (vi) g.vi else g.en) })
            }
            FilterChip(selected = false, onClick = onTools, label = { Text(if (vi) "Hiệu chuẩn và điều khiển" else "Calibration & control") })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (s.profile.limited) {
                Spacer(Modifier.height(12.dp))
                Note((if (vi) "Mạch: " else "Board: ") + (if (vi) s.profile.nameVi else s.profile.nameEn) + " · " + s.hwName, C.okBg, Color(0xFF1E6B3C))
            } else if (s.hwName.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Note((if (vi) "Mạch JBD \"${s.hwName}\" không có trong danh sách hồ sơ: app không giới hạn giá trị, hãy kiểm tra kỹ trước khi ghi."
                      else "JBD board \"${s.hwName}\" has no profile: no safety limits, check values before writing."))
            }
            if (group.locked && !s.unlocked) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (vi) "Nhóm này cần đăng nhập mới sửa được, giống JBDTools." else "This group needs login to edit, as in JBDTools.",
                        fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Button(onClick = { confirmUnlock = true }, shape = RoundedCornerShape(8.dp)) { Text(if (vi) "Đăng nhập" else "Log in") }
                }
            }
            val editable = hasData && (!group.locked || s.unlocked)
            SectionTitle(if (vi) group.vi else group.en)
            if (group == Group.BASIC) BasicTable(vm, vi, editable)
            else Card {
                Params.all.filter { it.group == group }.forEachIndexed { i, p ->
                    if (i > 0) Line()
                    ParamRow(vm, p, vi, editable && !p.readOnly)
                }
            }
            Spacer(Modifier.height(12.dp))
            Small(if (vi) "Ô viền cam là giá trị đã sửa nhưng chưa ghi. Thời gian trễ bảo vệ không được bằng 0. Ghi xong app tự đọc lại để kiểm tra."
                  else "Orange fields are edited but not written. Protection delays must not be 0. The app reads back after writing.")
            if (s.edits.isNotEmpty()) TextButton(onClick = { vm.discardEdits() }) { Text(if (vi) "Bỏ các thay đổi" else "Discard changes") }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (confirmWrite) {
        val lines = s.edits.entries.joinToString("\n") { (k, v) ->
            val p = Params.byKey.getValue(k)
            val old = s.raw[p.reg]?.let { p.decode(it) } ?: "?"
            "• ${p.label(vi)}: $old → $v ${p.unit}"
        }
        Confirm(if (vi) "Ghi ${s.edits.size} thay đổi vào BMS?" else "Write ${s.edits.size} changes to the BMS?",
            lines + "\n\n" + (if (vi) "App đã sao lưu cấu hình hiện tại. Ghi xong, bộ đếm lịch sử bảo vệ của BMS sẽ về 0 (theo JBD)."
                                  else "The current settings are backed up. Writing also resets the BMS protection counters (JBD behaviour)."),
            if (vi) "Ghi" else "Write", if (vi) "Huỷ" else "Cancel",
            onOk = { confirmWrite = false; vm.writeParams() }, onCancel = { confirmWrite = false })
    }
    if (confirmUnlock) {
        Confirm(if (vi) "Mở khoá cài đặt nâng cao" else "Unlock advanced settings",
            if (vi) "Các nhóm này ảnh hưởng trực tiếp tới an toàn của pin. Chỉ sửa khi bạn hiểu rõ từng thông số." else "These groups directly affect battery safety. Only change them if you understand each value.",
            if (vi) "Mở khoá" else "Unlock", if (vi) "Huỷ" else "Cancel",
            onOk = { confirmUnlock = false; vm.unlock() }, onCancel = { confirmUnlock = false })
    }
}

@Composable
private fun HeadButton(text: String, modifier: Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.height(44.dp), shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text(text, fontWeight = FontWeight.SemiBold) }

@Composable
private fun BasicTable(vm: AppViewModel, vi: Boolean, editable: Boolean) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) {
        Small(if (vi) "Thông số" else "Parameter", Modifier.weight(1f))
        Small(if (vi) "Bảo vệ" else "Trip", Modifier.width(76.dp).padding(start = 6.dp))
        Small(if (vi) "Phục hồi" else "Release", Modifier.width(76.dp).padding(start = 6.dp))
        Small(if (vi) "Trễ (s)" else "Delay (s)", Modifier.width(62.dp).padding(start = 6.dp))
    }
    Card {
        Params.basicRows.forEachIndexed { i, r ->
            if (i > 0) Line()
            Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (vi) r.vi else r.en, fontSize = 14.sp)
                    Small(r.unit + if (r.unit == "A") (if (vi) " · phục hồi tính bằng s" else " · release in s") else "")
                }
                ValueBox(vm, r.trigger, vi, editable, 70.dp)
                ValueBox(vm, r.release, vi, editable, 70.dp)
                ValueBox(vm, r.delay, vi, editable, 56.dp)
            }
        }
    }
}

@Composable
private fun ValueBox(vm: AppViewModel, key: String, vi: Boolean, editable: Boolean, w: androidx.compose.ui.unit.Dp) {
    val s by vm.ui.collectAsState()
    val p = Params.byKey.getValue(key)
    val changed = s.edits.containsKey(key)
    val error = s.edits[key]?.let { p.validate(it, vi) }
    OutlinedTextField(
        value = vm.valueOf(key), onValueChange = { vm.edit(key, it) }, enabled = editable, singleLine = true,
        isError = error != null,
        textStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = if (changed) C.changed else C.line,
            unfocusedContainerColor = if (changed) C.warnBg else Color(0xFFF7FAF8)),
        modifier = Modifier.padding(start = 6.dp).width(w))
}

@Composable
private fun ParamRow(vm: AppViewModel, p: Param, vi: Boolean, editable: Boolean) {
    val s by vm.ui.collectAsState()
    val value = vm.valueOf(p.key)
    val error = s.edits[p.key]?.let { p.validate(it, vi) }
    when (val k = p.kind) {
        is Kind.Bit -> ToggleRow(p.label(vi), value == "1", p.note(vi), enabled = editable) { vm.edit(p.key, if (it) "1" else "0") }
        is Kind.Table -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label(vi), fontSize = 14.sp)
                if (p.note(vi).isNotEmpty()) Small(p.note(vi))
            }
            var open by remember { mutableStateOf(false) }
            Box {
                OutlinedButton(onClick = { open = true }, enabled = editable, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.border(if (s.edits.containsKey(p.key)) 2.dp else 0.dp, C.changed, RoundedCornerShape(8.dp))) {
                    Text("${value.ifEmpty { "--" }} ${p.unit}", color = C.ink, fontWeight = FontWeight.SemiBold)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    k.values.forEach { v ->
                        DropdownMenuItem(text = { Text("$v ${p.unit}") }, onClick = { vm.edit(p.key, v.toString()); open = false })
                    }
                }
            }
        }
        else -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(p.label(vi), fontSize = 14.sp)
                val sub = listOfNotNull(p.note(vi).ifEmpty { null }, error).joinToString(" · ")
                if (sub.isNotEmpty()) Small(sub)
            }
            val changed = s.edits.containsKey(p.key)
            OutlinedTextField(
                value = value, onValueChange = { vm.edit(p.key, it) }, enabled = editable, singleLine = true, isError = error != null,
                suffix = { if (p.unit.isNotEmpty()) Text(p.unit, fontSize = 12.sp, color = C.muted) },
                textStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
                keyboardOptions = KeyboardOptions(keyboardType = if (p.kind is Kind.Text || p.kind is Kind.Date) KeyboardType.Text else KeyboardType.Decimal),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = if (changed) C.changed else C.line,
                    unfocusedContainerColor = if (changed) C.warnBg else Color(0xFFF7FAF8)),
                modifier = Modifier.padding(start = 10.dp).width(if (p.kind is Kind.Text || p.kind is Kind.Date) 160.dp else 130.dp))
        }
    }
}
