package vn.bms.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object C {
    val green = Color(0xFF00463C)
    val lime = Color(0xFFD7F36B)
    val ground = Color(0xFFF3F6F4)
    val line = Color(0xFFDFE6E2)
    val muted = Color(0xFF5B6B66)
    val ink = Color(0xFF10201C)
    val soft = Color(0xFFE8F0EC)
    val ok = Color(0xFF2F9E5A)
    val okBg = Color(0xFFE6F4EA)
    val warnBg = Color(0xFFFFF4E0)
    val warnInk = Color(0xFF6B4A00)
    val changed = Color(0xFFE08A00)
    val danger = Color(0xFFB3321F)
    val dangerBg = Color(0xFFFDE7E3)
    val hi = Color(0xFFD1432E)
    val lo = Color(0xFF1D6FB8)
    val headMuted = Color(0xFFCFE3D9)
}

val AppColors: ColorScheme = lightColorScheme(
    primary = C.green, onPrimary = Color.White, secondary = C.lime, onSecondary = C.green,
    background = C.ground, surface = Color.White, onSurface = C.ink, error = C.danger,
)

@Composable
fun AppTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = AppColors, content = content)

@Composable
fun Header(title: String, sub: String? = null, right: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(C.green).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            right()
        }
        if (sub != null) Text(sub, color = C.headMuted, fontSize = 13.sp)
    }
}

@Composable
fun Chip(text: String) = Text(text, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 4.dp))

@Composable
fun SectionTitle(text: String, trailing: @Composable () -> Unit = {}) =
    Row(Modifier.padding(start = 4.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = C.green, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        trailing()
    }

@Composable
fun Card(content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 4.dp)) { content() }

@Composable
fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(C.line))

@Composable
fun Note(text: String, bg: Color = C.warnBg, ink: Color = C.warnInk) =
    Text(text, color = ink, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().background(bg, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp))

@Composable
fun Small(text: String, modifier: Modifier = Modifier) = Text(text, color = C.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = modifier)

@Composable
fun Metric(label: String, value: String, modifier: Modifier = Modifier) =
    Column(modifier.background(Color.White, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Text(label, color = C.muted, fontSize = 12.sp)
        Text(value, color = C.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }

@Composable
fun ToggleRow(label: String, checked: Boolean, sub: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp)
            if (!sub.isNullOrEmpty()) Small(sub)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled,
            colors = SwitchDefaults.colors(checkedTrackColor = C.ok))
    }

@Composable
fun ExperimentalTag(vi: Boolean) = Text(if (vi) "Thử nghiệm" else "Experimental", color = C.warnInk, fontSize = 11.sp,
    fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp).background(C.warnBg, RoundedCornerShape(6.dp))
        .border(1.dp, C.changed, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp))

@Composable
fun Confirm(title: String, text: String, ok: String, cancel: String, onOk: () -> Unit, onCancel: () -> Unit) =
    AlertDialog(onDismissRequest = onCancel, title = { Text(title) }, text = { Text(text) },
        confirmButton = { TextButton(onClick = onOk) { Text(ok, color = C.danger, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(cancel) } })

val gap8 = Arrangement.spacedBy(8.dp)
