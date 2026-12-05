package vn.bms.app

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import vn.bms.app.ble.BleClient
import vn.bms.app.ble.Link
import vn.bms.app.protocol.BasicInfo
import vn.bms.app.protocol.BoardProfile
import vn.bms.app.protocol.ErrorCounts
import vn.bms.app.protocol.Jbd
import vn.bms.app.protocol.Params
import vn.bms.app.protocol.Parse
import vn.bms.app.protocol.Profiles
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SavedPack(val name: String, val address: String, val note: String)

data class UiState(
    val vi: Boolean = true,
    val savedPacks: List<SavedPack> = emptyList(),
    val autoConnect: Boolean = true,
    val pollMs: Long = 2000,
    val notify: Boolean = true,
    val connectedName: String = "",
    val connectedAddress: String = "",
    val info: BasicInfo? = null,
    val cells: List<Int> = emptyList(),
    val hwName: String = "",
    val profile: BoardProfile = Profiles.genericJbd,
    val lastUpdate: Long = 0,
    val raw: Map<Int, ByteArray> = emptyMap(),
    val edits: Map<String, String> = emptyMap(),
    val readAt: String = "",
    val errorCounts: List<Int>? = null,
    val unlocked: Boolean = false,
    val busy: String? = null,
    val message: String? = null,
    val logs: List<String> = emptyList(),
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("bms", Context.MODE_PRIVATE)
    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui

    val ble = BleClient(app) { line -> addLog(line) }
    val devices = ble.devices
    val link: StateFlow<Link> = ble.link

    private var pollJob: Job? = null
    @Volatile private var inSession = false

    init {
        _ui.update {
            it.copy(
                vi = prefs.getBoolean("vi", true),
                autoConnect = prefs.getBoolean("auto", true),
                pollMs = prefs.getLong("poll", 2000),
                notify = prefs.getBoolean("notify", true),
                savedPacks = loadPacks(),
            )
        }
    }

    fun t(vi: String, en: String) = if (_ui.value.vi) vi else en

    private fun addLog(line: String) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        _ui.update { it.copy(logs = (it.logs + "$ts $line").takeLast(200)) }
    }

    fun say(msg: String?) = _ui.update { it.copy(message = msg) }

    // ---------- preferences ----------
    fun setVi(v: Boolean) { prefs.edit().putBoolean("vi", v).apply(); _ui.update { it.copy(vi = v) } }
    fun setAuto(v: Boolean) { prefs.edit().putBoolean("auto", v).apply(); _ui.update { it.copy(autoConnect = v) } }
    fun setNotify(v: Boolean) { prefs.edit().putBoolean("notify", v).apply(); _ui.update { it.copy(notify = v) } }
    fun setPoll(ms: Long) { prefs.edit().putLong("poll", ms).apply(); _ui.update { it.copy(pollMs = ms) } }

    private fun loadPacks(): List<SavedPack> =
        (prefs.getString("packs", "") ?: "").lines().filter { it.isNotBlank() }.mapNotNull {
            val p = it.split('\t'); if (p.size >= 2) SavedPack(p[0], p[1], p.getOrElse(2) { "" }) else null
        }

    private fun savePacks(list: List<SavedPack>) {
        prefs.edit().putString("packs", list.joinToString("\n") { "${it.name}\t${it.address}\t${it.note}" }).apply()
        _ui.update { it.copy(savedPacks = list) }
    }

    fun renamePack(address: String, name: String) =
        savePacks(_ui.value.savedPacks.map { if (it.address == address) it.copy(name = name) else it })

    fun forgetPack(address: String) = savePacks(_ui.value.savedPacks.filter { it.address != address })

    // ---------- connection ----------
    fun scan() { if (!ble.bluetoothOn) say(t("Hãy bật Bluetooth", "Turn Bluetooth on")) else ble.startScan() }
    fun stopScan() = ble.stopScan()

    fun connect(address: String, name: String) = viewModelScope.launch {
        _ui.update { it.copy(busy = t("Đang kết nối…", "Connecting…")) }
        val ok = ble.connect(address)
        _ui.update { it.copy(busy = null) }
        if (!ok) { say(t("Không kết nối được. Ngắt app khác đang nối BMS rồi thử lại.", "Could not connect. Close other apps using the BMS and retry.")); return@launch }
        _ui.update { it.copy(connectedName = name, connectedAddress = address, raw = emptyMap(), edits = emptyMap(), errorCounts = null, hwName = "") }
        try {
            val hw = Parse.text(ble.request(Jbd.CMD_HWVER))
            _ui.update { it.copy(hwName = hw, profile = Profiles.match(hw)) }
        } catch (e: Exception) { addLog("hw name: ${e.message}") }
        val packs = _ui.value.savedPacks
        if (packs.none { it.address == address }) savePacks(packs + SavedPack(name, address, ""))
        startPolling()
    }

    fun disconnect() {
        pollJob?.cancel()
        ble.disconnect()
        _ui.update { it.copy(info = null, cells = emptyList(), connectedAddress = "", unlocked = false) }
    }

    private fun startPolling() {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (isActive) {
                if (!inSession && link.value == Link.CONNECTED) {
                    try {
                        val info = Parse.basic(ble.request(Jbd.CMD_BASIC))
                        val cells = Parse.cells(ble.request(Jbd.CMD_CELLS))
                        val before = _ui.value.info?.protection ?: 0
                        if (info.protection != 0 && info.protection != before && _ui.value.notify) alarm(info.protection)
                        _ui.update { s ->
                            val packs = s.savedPacks.map {
                                if (it.address == s.connectedAddress) it.copy(note = "${info.cellCount}S") else it
                            }
                            s.copy(info = info, cells = cells, lastUpdate = System.currentTimeMillis(), savedPacks = packs)
                        }
                    } catch (e: Exception) { addLog("poll: ${e.message}") }
                }
                if (link.value == Link.LOST) { say(t("Mất kết nối với BMS", "Lost connection to the BMS")); break }
                delay(_ui.value.pollMs)
            }
        }
    }

    /** Runs [block] inside one factory-mode session. Exit saves only when [save] is true. */
    private suspend fun <T> session(save: Boolean, block: suspend () -> T): T {
        inSession = true
        try {
            ble.request(Jbd.REG_ENTER_FACTORY, Jbd.ENTER_FACTORY, write = true)
            try {
                return block()
            } finally {
                ble.request(Jbd.REG_EXIT_FACTORY, if (save) Jbd.EXIT_SAVE else Jbd.EXIT_NO_SAVE, write = true)
            }
        } finally {
            inSession = false
        }
    }

    private fun job(label: String, block: suspend () -> Unit) = viewModelScope.launch {
        if (link.value != Link.CONNECTED) { say(t("Chưa kết nối BMS", "Not connected")); return@launch }
        _ui.update { it.copy(busy = label) }
        try { block() } catch (e: Exception) {
            addLog("error: ${e.message}")
            say(t("Lỗi: ", "Error: ") + (e.message ?: ""))
        } finally { _ui.update { it.copy(busy = null) } }
    }

    // ---------- MOS and balance ----------
    /** JBD 0xE1: byte 1 bit0 = charge OFF, bit1 = discharge OFF. */
    fun setMos(chargeOn: Boolean, dischargeOn: Boolean) = job(t("Đang gửi lệnh MOS…", "Sending MOS command…")) {
        val v = (if (chargeOn) 0 else 1) or (if (dischargeOn) 0 else 2)
        session(save = false) { ble.request(Jbd.REG_MOSFET, byteArrayOf(0, v.toByte()), write = true) }
        say(t("Đã gửi lệnh", "Command sent"))
    }

    /** Balance on/off = function configuration bit 0x04 (register 0x2D). */
    fun setBalance(on: Boolean) = job(t("Đang ghi cân bằng…", "Writing balance…")) {
        session(save = true) {
            val cur = ble.request(0x2D)
            val p = Params.byKey.getValue("f_bal")
            ble.request(0x2D, p.encode(cur, if (on) "1" else "0"), write = true)
            _ui.update { it.copy(raw = it.raw + (0x2D to p.encode(cur, if (on) "1" else "0"))) }
        }
        say(t("Đã ghi", "Written"))
    }

    fun balanceEnabled(): Boolean? = _ui.value.raw[0x2D]?.let { Params.byKey.getValue("f_bal").decode(it) == "1" }

    // ---------- parameters ----------
    fun readParams() = job(t("Đang đọc thông số…", "Reading parameters…")) {
        val raw = LinkedHashMap<Int, ByteArray>()
        var counts: List<Int>? = null
        session(save = false) {
            for (reg in Params.registers) {
                try { raw[reg] = ble.request(reg) } catch (e: Exception) { addLog("reg 0x%02X: %s".format(reg, e.message)) }
            }
            counts = try { ErrorCounts.parse(ble.request(Jbd.REG_ERROR_COUNTS)) } catch (e: Exception) { null }
        }
        val at = SimpleDateFormat("HH:mm", Locale.US).format(Date())
        _ui.update { it.copy(raw = raw, edits = emptyMap(), readAt = at, errorCounts = counts) }
        prefs.edit().putString("backup_" + _ui.value.connectedAddress, exportJson()).apply()
        say(t("Đã đọc ${raw.size} thanh ghi", "Read ${raw.size} registers"))
    }

    fun edit(key: String, text: String) = _ui.update { s ->
        val p = Params.byKey[key] ?: return@update s
        val orig = s.raw[p.reg]?.let { p.decode(it) }
        s.copy(edits = if (text == orig) s.edits - key else s.edits + (key to text))
    }

    fun discardEdits() = _ui.update { it.copy(edits = emptyMap()) }

    fun valueOf(key: String): String {
        val s = _ui.value
        val p = Params.byKey[key] ?: return ""
        return s.edits[key] ?: s.raw[p.reg]?.let { p.decode(it) } ?: ""
    }

    /** Errors in pending edits, including the board profile's safety limits. */
    fun problems(): List<String> {
        val s = _ui.value
        val out = ArrayList<String>()
        for ((k, v) in s.edits) {
            val p = Params.byKey[k] ?: continue
            p.validate(v, s.vi)?.let { out.add("${p.label(s.vi)}: $it") }
        }
        val prof = s.profile
        if (prof.limited) {
            s.edits["cells"]?.toDoubleOrNull()?.let {
                if (it < prof.minCells || it > prof.maxCells)
                    out.add(t("Số cell phải từ ${prof.minCells} đến ${prof.maxCells}", "Cells must be ${prof.minCells}–${prof.maxCells}"))
            }
            val grade = prof.gradeFor(s.hwName)
            if (grade != null) {
                s.edits["chgoc"]?.toDoubleOrNull()?.let { if (it > grade.maxChargeOc) out.add(t("Quá dòng sạc vượt mức của mạch (${grade.maxChargeOc} A)", "Charge OC above board rating (${grade.maxChargeOc} A)")) }
                s.edits["dsgoc"]?.toDoubleOrNull()?.let { if (it > grade.maxDischargeOc) out.add(t("Quá dòng xả vượt mức của mạch (${grade.maxDischargeOc} A)", "Discharge OC above board rating (${grade.maxDischargeOc} A)")) }
            }
        }
        return out
    }

    fun writeParams() = job(t("Đang ghi thông số…", "Writing parameters…")) {
        val s = _ui.value
        if (problems().isNotEmpty()) { say(problems().first()); return@job }
        prefs.edit().putString("backup_" + s.connectedAddress, exportJson()).apply()
        val writes = Params.buildWrites(s.raw, s.edits)
        session(save = true) {
            for ((reg, data) in writes) ble.request(reg, data, write = true)
        }
        say(t("Đã ghi ${writes.size} thanh ghi. Đang đọc lại để kiểm tra…", "Wrote ${writes.size} registers. Reading back…"))
        delay(500)
        readParams()
    }

    fun exportJson(): String {
        val s = _ui.value
        val regs = JSONObject()
        for ((reg, data) in s.raw) regs.put("0x%02X".format(reg), Jbd.hex(data).replace(" ", ""))
        return JSONObject().put("app", "bms").put("hw", s.hwName).put("cells", s.info?.cellCount ?: 0)
            .put("registers", regs).toString(2)
    }

    /** Loads a saved file as pending edits; nothing is written until the user presses Write. */
    fun importJson(text: String) {
        try {
            val regs = JSONObject(text).getJSONObject("registers")
            val raw = HashMap<Int, ByteArray>()
            for (k in regs.keys()) {
                val h = regs.getString(k)
                raw[Integer.decode(k)] = ByteArray(h.length / 2) { h.substring(2 * it, 2 * it + 2).toInt(16).toByte() }
            }
            val s = _ui.value
            val edits = HashMap<String, String>()
            for (p in Params.all) {
                val r = raw[p.reg] ?: continue
                val v = p.decode(r)
                if (s.raw[p.reg]?.let { p.decode(it) } != v) edits[p.key] = v
            }
            _ui.update { it.copy(edits = edits) }
            say(t("Đã nạp ${edits.size} thay đổi từ file. Kiểm tra rồi bấm Ghi.", "Loaded ${edits.size} changes. Check, then press Write."))
        } catch (e: Exception) { say(t("File không hợp lệ", "Invalid file")) }
    }

    fun unlock() = _ui.update { it.copy(unlocked = true) }
    fun lock() = _ui.update { it.copy(unlocked = false) }

    // ---------- other functions ----------
    fun resetBms() = job(t("Đang khởi động lại BMS…", "Resetting BMS…")) {
        ble.request(Jbd.REG_RESET, Jbd.be16(0x4321), write = true)
        say(t("Đã gửi lệnh khởi động lại", "Reset sent"))
    }

    /** Exit with save (28 28) also clears the protection counters (0xAA). */
    fun clearRecords() = job(t("Đang xoá lịch sử…", "Clearing history…")) {
        session(save = true) { }
        _ui.update { it.copy(errorCounts = null) }
        say(t("Đã xoá lịch sử bảo vệ", "Protection history cleared"))
    }

    // Experimental: encodings below are not in JBD's public documents. Test on a JBD board first.
    fun calibrateCells(values: Map<Int, Int>) = job(t("Đang hiệu chuẩn áp…", "Calibrating voltage…")) {
        session(save = true) { for ((i, mv) in values) if (mv > 0) ble.request(0xB0 + i, Jbd.be16(mv), write = true) }
        say(t("Đã gửi hiệu chuẩn áp", "Voltage calibration sent"))
    }

    fun calibrateTemps(values: Map<Int, Double>) = job(t("Đang hiệu chuẩn nhiệt…", "Calibrating temperature…")) {
        session(save = true) { for ((i, c) in values) ble.request(0xD0 + i, Jbd.be16((c * 10).toInt() + 2731), write = true) }
        say(t("Đã gửi hiệu chuẩn nhiệt", "Temperature calibration sent"))
    }

    /** 0xAD zero, 0xAE charge, 0xAF discharge; current in 10 mA units like the other current registers. */
    fun calibrateCurrent(reg: Int, mA: Int) = job(t("Đang hiệu chuẩn dòng…", "Calibrating current…")) {
        session(save = true) { ble.request(reg, Jbd.be16(mA / 10), write = true) }
        say(t("Đã gửi hiệu chuẩn dòng", "Current calibration sent"))
    }

    fun setRemainingCapacity(ah: Double) = job(t("Đang sửa dung lượng…", "Setting capacity…")) {
        session(save = true) { ble.request(Jbd.REG_CAPACITY, Jbd.be16((ah * 100).toInt()), write = true) }
        say(t("Đã gửi dung lượng mới", "Capacity sent"))
    }

    fun sendPassword(pw: String) = job(t("Đang gửi mật khẩu…", "Sending password…")) {
        val b = pw.toByteArray(Charsets.US_ASCII)
        ble.request(Jbd.REG_PASSWORD, byteArrayOf(b.size.toByte()) + b, write = true)
        say(t("Đã gửi mật khẩu", "Password sent"))
    }

    private fun alarm(bits: Int) {
        val ctx = getApplication<Application>()
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(android.app.NotificationChannel("alarm", t("Cảnh báo pin", "Battery alarms"),
                android.app.NotificationManager.IMPORTANCE_HIGH))
        }
        val text = vn.bms.app.protocol.Protection.active(bits, _ui.value.vi).joinToString(", ")
        val n = androidx.core.app.NotificationCompat.Builder(ctx, "alarm")
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(_ui.value.connectedName + ": " + t("bảo vệ", "protection"))
            .setContentText(text).setAutoCancel(true).build()
        try { nm.notify(1, n) } catch (e: SecurityException) { addLog("notify: no permission") }
    }

    override fun onCleared() { pollJob?.cancel(); ble.disconnect() }
}
