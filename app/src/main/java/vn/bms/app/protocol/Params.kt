package vn.bms.app.protocol

import kotlin.math.roundToInt

enum class Group(val vi: String, val en: String, val locked: Boolean) {
    BASIC("Bảo vệ cơ bản", "Basic protection", false),
    ADVANCED("Bảo vệ nâng cao", "Advanced protection", true),
    FUNCTION("Cấu hình chức năng", "Function configuration", true),
    NTC("Cảm biến nhiệt (NTC)", "Temperature sensors (NTC)", true),
    BALANCE("Cân bằng", "Balance", true),
    CAPACITY("Cấu hình dung lượng", "Capacity configuration", true),
    OTHER("Thông tin khác", "Other information", false),
}

/** How one parameter is stored inside its 2-byte (or string) register. Byte 0 = high byte. */
sealed class Kind {
    /** Unsigned 16 bit; shown value = raw / div. */
    data class U16(val div: Int = 1, val decimals: Int = 0) : Kind()
    /** Signed 16 bit; shown value = sign * raw / div (discharge over-current is stored negative). */
    data class S16(val div: Int = 1, val decimals: Int = 0, val sign: Int = 1) : Kind()
    /** 0.1 K, shown in °C. */
    object Temp : Kind()
    /** One byte of the register (0 = high, 1 = low). */
    data class Byte8(val byte: Int) : Kind()
    /** Index into a table, stored in some bits of one byte. */
    data class Table(val byte: Int, val mask: Int, val shift: Int, val values: List<Int>) : Kind()
    /** One bit of the 16 bit register. */
    data class Bit(val mask: Int) : Kind()
    object Date : Kind()
    object Text : Kind()
}

data class Param(
    val key: String,
    val reg: Int,
    val kind: Kind,
    val group: Group,
    val vi: String,
    val en: String,
    val unit: String = "",
    val min: Double? = null,
    val max: Double? = null,
    val readOnly: Boolean = false,
    val noteVi: String = "",
    val noteEn: String = "",
) {
    fun label(vietnamese: Boolean) = if (vietnamese) vi else en
    fun note(vietnamese: Boolean) = if (vietnamese) noteVi else noteEn
    val isBool: Boolean get() = kind is Kind.Bit
    val isTable: Boolean get() = kind is Kind.Table

    /** Text shown in the app for the register's raw bytes. */
    fun decode(raw: ByteArray): String {
        if (kind is Kind.Text) return Parse.text(raw)
        if (raw.size < 2) return ""
        return when (kind) {
            is Kind.U16 -> fmt(Jbd.u16(raw, 0).toDouble() / kind.div, kind.decimals)
            is Kind.S16 -> fmt(kind.sign * Jbd.s16(raw, 0).toDouble() / kind.div, kind.decimals)
            Kind.Temp -> fmt((Jbd.u16(raw, 0) - 2731) / 10.0, 1)
            is Kind.Byte8 -> (raw[kind.byte].toInt() and 0xFF).toString()
            is Kind.Table -> {
                val i = ((raw[kind.byte].toInt() and 0xFF) and kind.mask) shr kind.shift
                kind.values.getOrNull(i)?.toString() ?: "?"
            }
            is Kind.Bit -> if ((Jbd.u16(raw, 0) and kind.mask) != 0) "1" else "0"
            Kind.Date -> Parse.dateString(Jbd.u16(raw, 0))
            Kind.Text -> Parse.text(raw)
        }
    }

    /** Validates [text]; returns null if it is acceptable, else a message. */
    fun validate(text: String, vietnamese: Boolean): String? {
        val t = text.trim()
        when (kind) {
            Kind.Text -> return if (t.length > 31) (if (vietnamese) "Tối đa 31 ký tự" else "31 characters max") else null
            Kind.Date -> return if (parseDate(t) == null) (if (vietnamese) "Nhập dạng ngày/tháng/năm" else "Use dd/mm/yyyy") else null
            is Kind.Bit -> return if (t == "0" || t == "1") null else "0/1"
            is Kind.Table -> return if (t.toIntOrNull() in kind.values) null else
                (if (vietnamese) "Chọn một trong: " else "One of: ") + kind.values.joinToString(", ")
            else -> {}
        }
        val v = t.replace(',', '.').toDoubleOrNull()
            ?: return if (vietnamese) "Không phải số" else "Not a number"
        if (min != null && v < min) return (if (vietnamese) "Nhỏ nhất " else "Minimum ") + fmtPlain(min)
        if (max != null && v > max) return (if (vietnamese) "Lớn nhất " else "Maximum ") + fmtPlain(max)
        return null
    }

    /** New raw bytes for the register, starting from [current] so shared bits stay untouched. */
    fun encode(current: ByteArray, text: String): ByteArray {
        val t = text.trim()
        if (kind is Kind.Text) {
            val s = t.toByteArray(Charsets.US_ASCII).take(31).toByteArray()
            return byteArrayOf(s.size.toByte()) + s
        }
        val cur = if (current.size >= 2) current.copyOf(2) else ByteArray(2)
        fun num() = t.replace(',', '.').toDouble()
        return when (kind) {
            is Kind.U16 -> Jbd.be16((num() * kind.div).roundToInt().coerceIn(0, 0xFFFF))
            is Kind.S16 -> Jbd.be16((kind.sign * num() * kind.div).roundToInt().coerceIn(-32768, 32767) and 0xFFFF)
            Kind.Temp -> Jbd.be16((num() * 10).roundToInt() + 2731)
            is Kind.Byte8 -> cur.also { it[kind.byte] = num().roundToInt().coerceIn(0, 255).toByte() }
            is Kind.Table -> cur.also {
                val i = kind.values.indexOf(t.toInt())
                val b = it[kind.byte].toInt() and 0xFF
                it[kind.byte] = ((b and kind.mask.inv()) or ((i shl kind.shift) and kind.mask)).toByte()
            }
            is Kind.Bit -> {
                val v = Jbd.u16(cur, 0)
                Jbd.be16(if (t == "1") v or kind.mask else v and kind.mask.inv())
            }
            Kind.Date -> {
                val (d, m, y) = parseDate(t)!!
                Jbd.be16(Parse.packDate(d, m, y))
            }
            Kind.Text -> error("handled above")
        }
    }

    companion object {
        fun fmt(v: Double, decimals: Int): String = if (decimals == 0) v.roundToInt().toString() else "%.${decimals}f".format(v)
        private fun fmtPlain(v: Double) = if (v == v.roundToInt().toDouble()) v.roundToInt().toString() else v.toString()
        fun parseDate(t: String): Triple<Int, Int, Int>? {
            val p = t.split('/', '-', '.').mapNotNull { it.trim().toIntOrNull() }
            if (p.size != 3) return null
            val (d, m, y) = p
            if (d !in 1..31 || m !in 1..12 || y !in 2000..2127) return null
            return Triple(d, m, y)
        }
    }
}

/** A row of the basic protection table: trigger, release and delay. */
data class BasicRow(val vi: String, val en: String, val unit: String, val trigger: String, val release: String, val delay: String)

/** Register map, from JBDTools and the open source jbdtool project. */
object Params {
    private val mV = "mV"
    private val dsgOc2 = listOf(8, 11, 14, 17, 19, 22, 25, 28, 31, 33, 36, 39, 42, 44, 47, 50)
    private val dsgOc2Delay = listOf(8, 20, 40, 80, 160, 320, 640, 1280)
    private val scValues = listOf(22, 33, 44, 56, 67, 78, 89, 100)
    private val scDelay = listOf(70, 100, 200, 400)
    private val hwOvDelay = listOf(1, 2, 4, 8)
    private val hwUvDelay = listOf(1, 4, 8, 16)

    private fun d(key: String, reg: Int, byte: Int, vi: String, en: String) =
        Param(key, reg, Kind.Byte8(byte), Group.BASIC, vi, en, "s", 1.0, 255.0,
            noteVi = "Không được bằng 0", noteEn = "Must not be 0")

    val all: List<Param> = listOf(
        // Basic protection
        Param("covp", 0x24, Kind.U16(), Group.BASIC, "Quá áp cell", "Cell over-voltage", mV, 1000.0, 5000.0),
        Param("covp_rel", 0x25, Kind.U16(), Group.BASIC, "Phục hồi quá áp cell", "Cell OV release", mV, 1000.0, 5000.0),
        d("covp_delay", 0x3D, 1, "Trễ quá áp cell", "Cell OV delay"),
        Param("cuvp", 0x26, Kind.U16(), Group.BASIC, "Thấp áp cell", "Cell under-voltage", mV, 1000.0, 5000.0),
        Param("cuvp_rel", 0x27, Kind.U16(), Group.BASIC, "Phục hồi thấp áp cell", "Cell UV release", mV, 1000.0, 5000.0),
        d("cuvp_delay", 0x3D, 0, "Trễ thấp áp cell", "Cell UV delay"),
        Param("povp", 0x20, Kind.U16(100, 2), Group.BASIC, "Quá áp tổng", "Pack over-voltage", "V", 1.0, 655.0),
        Param("povp_rel", 0x21, Kind.U16(100, 2), Group.BASIC, "Phục hồi quá áp tổng", "Pack OV release", "V", 1.0, 655.0),
        d("povp_delay", 0x3C, 1, "Trễ quá áp tổng", "Pack OV delay"),
        Param("puvp", 0x22, Kind.U16(100, 2), Group.BASIC, "Thấp áp tổng", "Pack under-voltage", "V", 1.0, 655.0),
        Param("puvp_rel", 0x23, Kind.U16(100, 2), Group.BASIC, "Phục hồi thấp áp tổng", "Pack UV release", "V", 1.0, 655.0),
        d("puvp_delay", 0x3C, 0, "Trễ thấp áp tổng", "Pack UV delay"),
        Param("chgot", 0x18, Kind.Temp, Group.BASIC, "Sạc quá nhiệt", "Charge over-temp", "°C", -40.0, 120.0),
        Param("chgot_rel", 0x19, Kind.Temp, Group.BASIC, "Phục hồi sạc quá nhiệt", "Charge OT release", "°C", -40.0, 120.0),
        d("chgot_delay", 0x3A, 1, "Trễ sạc quá nhiệt", "Charge OT delay"),
        Param("chgut", 0x1A, Kind.Temp, Group.BASIC, "Sạc nhiệt thấp", "Charge under-temp", "°C", -40.0, 120.0),
        Param("chgut_rel", 0x1B, Kind.Temp, Group.BASIC, "Phục hồi sạc nhiệt thấp", "Charge UT release", "°C", -40.0, 120.0),
        d("chgut_delay", 0x3A, 0, "Trễ sạc nhiệt thấp", "Charge UT delay"),
        Param("dsgot", 0x1C, Kind.Temp, Group.BASIC, "Xả quá nhiệt", "Discharge over-temp", "°C", -40.0, 120.0),
        Param("dsgot_rel", 0x1D, Kind.Temp, Group.BASIC, "Phục hồi xả quá nhiệt", "Discharge OT release", "°C", -40.0, 120.0),
        d("dsgot_delay", 0x3B, 1, "Trễ xả quá nhiệt", "Discharge OT delay"),
        Param("dsgut", 0x1E, Kind.Temp, Group.BASIC, "Xả nhiệt thấp", "Discharge under-temp", "°C", -40.0, 120.0),
        Param("dsgut_rel", 0x1F, Kind.Temp, Group.BASIC, "Phục hồi xả nhiệt thấp", "Discharge UT release", "°C", -40.0, 120.0),
        d("dsgut_delay", 0x3B, 0, "Trễ xả nhiệt thấp", "Discharge UT delay"),
        Param("chgoc", 0x28, Kind.S16(100, 1), Group.BASIC, "Quá dòng sạc", "Charge over-current", "A", 0.1, 327.0),
        Param("chgoc_rel", 0x3E, Kind.Byte8(1), Group.BASIC, "Phục hồi quá dòng sạc", "Charge OC release", "s", 0.0, 255.0),
        d("chgoc_delay", 0x3E, 0, "Trễ quá dòng sạc", "Charge OC delay"),
        Param("dsgoc", 0x29, Kind.S16(100, 1, sign = -1), Group.BASIC, "Quá dòng xả", "Discharge over-current", "A", 0.1, 327.0),
        Param("dsgoc_rel", 0x3F, Kind.Byte8(1), Group.BASIC, "Phục hồi quá dòng xả", "Discharge OC release", "s", 0.0, 255.0),
        d("dsgoc_delay", 0x3F, 0, "Trễ quá dòng xả", "Discharge OC delay"),

        // Advanced protection
        Param("double_ocsc", 0x38, Kind.Bit(0x8000), Group.ADVANCED, "Nhân đôi ngưỡng quá dòng và ngắn mạch", "Double OC and SC values"),
        Param("dsgoc2", 0x38, Kind.Table(1, 0x0F, 0, dsgOc2), Group.ADVANCED, "Quá dòng xả cấp 2", "Discharge OC 2", mV,
            noteVi = "Sụt áp trên điện trở shunt", noteEn = "Voltage across the shunt"),
        Param("dsgoc2_delay", 0x38, Kind.Table(1, 0x70, 4, dsgOc2Delay), Group.ADVANCED, "Trễ quá dòng cấp 2", "OC 2 delay", "ms"),
        Param("sc", 0x38, Kind.Table(0, 0x07, 0, scValues), Group.ADVANCED, "Ngưỡng ngắn mạch", "Short circuit value", mV,
            noteVi = "Sụt áp trên điện trở shunt", noteEn = "Voltage across the shunt"),
        Param("sc_delay", 0x38, Kind.Table(0, 0x18, 3, scDelay), Group.ADVANCED, "Trễ ngắn mạch", "Short circuit delay", "µs"),
        Param("hcovp", 0x36, Kind.U16(), Group.ADVANCED, "Quá áp cell phần cứng", "Hardware cell OV", mV, 1000.0, 5000.0),
        Param("hcovp_delay", 0x39, Kind.Table(0, 0x30, 4, hwOvDelay), Group.ADVANCED, "Trễ quá áp phần cứng", "Hardware OV delay", "s"),
        Param("hcuvp", 0x37, Kind.U16(), Group.ADVANCED, "Thấp áp cell phần cứng", "Hardware cell UV", mV, 1000.0, 5000.0),
        Param("hcuvp_delay", 0x39, Kind.Table(0, 0xC0, 6, hwUvDelay), Group.ADVANCED, "Trễ thấp áp phần cứng", "Hardware UV delay", "s"),
        Param("sc_rel", 0x39, Kind.Byte8(1), Group.ADVANCED, "Thời gian phục hồi ngắn mạch", "Short circuit release", "s", 0.0, 255.0),

        // Function configuration (0x2D)
        Param("f_switch", 0x2D, Kind.Bit(0x0001), Group.FUNCTION, "Công tắc", "Switch"),
        Param("f_load", 0x2D, Kind.Bit(0x0002), Group.FUNCTION, "Khoá tải", "Load lock"),
        Param("f_bal", 0x2D, Kind.Bit(0x0004), Group.FUNCTION, "Cân bằng", "Balance"),
        Param("f_chgbal", 0x2D, Kind.Bit(0x0008), Group.FUNCTION, "Cân bằng khi sạc", "Balance only when charging"),
        Param("f_led", 0x2D, Kind.Bit(0x0010), Group.FUNCTION, "Đèn LED", "LED"),
        Param("f_lednum", 0x2D, Kind.Bit(0x0020), Group.FUNCTION, "Số lượng LED", "LED number"),
        Param("f_rtc", 0x2D, Kind.Bit(0x0040), Group.FUNCTION, "Lưu lịch sử", "History"),
        Param("f_edv", 0x2D, Kind.Bit(0x0080), Group.FUNCTION, "EDV-EN", "EDV-EN"),
        Param("f_gps", 0x2D, Kind.Bit(0x0100), Group.FUNCTION, "Chế độ GPS", "GPS mode"),
        Param("f_buzzer", 0x2D, Kind.Bit(0x0200), Group.FUNCTION, "Còi", "Buzzer"),

        // NTC (0x2E)
        *(0 until 8).map { i ->
            Param("ntc${i + 1}", 0x2E, Kind.Bit(1 shl i), Group.NTC, "Bật cảm biến ${i + 1}", "Enable sensor ${i + 1}")
        }.toTypedArray(),

        // Balance
        Param("bal_start", 0x2A, Kind.U16(), Group.BALANCE, "Điện áp bắt đầu cân bằng", "Balance start voltage", mV, 1000.0, 5000.0),
        Param("bal_window", 0x2B, Kind.U16(), Group.BALANCE, "Độ chính xác cân bằng", "Balance accuracy", mV, 1.0, 1000.0,
            noteVi = "Lệch áp để bật cân bằng", noteEn = "Cell difference that starts balancing"),
        Param("gps_off", 0x40, Kind.U16(), Group.BALANCE, "Áp tắt GPS", "GPS off voltage", mV, 0.0, 5000.0, noteVi = "Chỉ bản GPS", noteEn = "GPS version only"),
        Param("gps_time", 0x41, Kind.U16(), Group.BALANCE, "Trễ tắt GPS", "GPS off delay", "s", 0.0, 65535.0, noteVi = "Chỉ bản GPS", noteEn = "GPS version only"),

        // Capacity
        Param("design_cap", 0x10, Kind.U16(100, 2), Group.CAPACITY, "Dung lượng danh định", "Nominal capacity", "Ah", 0.1, 655.0),
        Param("cycle_cap", 0x11, Kind.U16(100, 2), Group.CAPACITY, "Dung lượng chu kỳ", "Cycle capacity", "Ah", 0.1, 655.0,
            noteVi = "Thường bằng 80% danh định", noteEn = "Usually 80% of nominal"),
        Param("cell_full", 0x12, Kind.U16(), Group.CAPACITY, "Điện áp cell đầy", "Cell full voltage", mV, 1000.0, 5000.0),
        Param("cell_empty", 0x13, Kind.U16(), Group.CAPACITY, "Điện áp cell cắt", "Cell cut-off voltage", mV, 1000.0, 5000.0),
        Param("dsg_rate", 0x14, Kind.U16(10, 1), Group.CAPACITY, "Tỉ lệ tự xả", "Self-discharge rate", "%", 0.0, 100.0,
            noteVi = "Nên để mặc định", noteEn = "Keep the default"),
        Param("vcap100", 0x47, Kind.U16(), Group.CAPACITY, "Áp cell ở 100%", "Cell voltage at 100%", mV, 1000.0, 5000.0),
        Param("vcap90", 0x42, Kind.U16(), Group.CAPACITY, "Áp cell ở 90%", "Cell voltage at 90%", mV, 1000.0, 5000.0),
        Param("vcap80", 0x32, Kind.U16(), Group.CAPACITY, "Áp cell ở 80%", "Cell voltage at 80%", mV, 1000.0, 5000.0),
        Param("vcap70", 0x43, Kind.U16(), Group.CAPACITY, "Áp cell ở 70%", "Cell voltage at 70%", mV, 1000.0, 5000.0),
        Param("vcap60", 0x33, Kind.U16(), Group.CAPACITY, "Áp cell ở 60%", "Cell voltage at 60%", mV, 1000.0, 5000.0),
        Param("vcap50", 0x44, Kind.U16(), Group.CAPACITY, "Áp cell ở 50%", "Cell voltage at 50%", mV, 1000.0, 5000.0),
        Param("vcap40", 0x34, Kind.U16(), Group.CAPACITY, "Áp cell ở 40%", "Cell voltage at 40%", mV, 1000.0, 5000.0),
        Param("vcap30", 0x45, Kind.U16(), Group.CAPACITY, "Áp cell ở 30%", "Cell voltage at 30%", mV, 1000.0, 5000.0),
        Param("vcap20", 0x35, Kind.U16(), Group.CAPACITY, "Áp cell ở 20%", "Cell voltage at 20%", mV, 1000.0, 5000.0),
        Param("vcap10", 0x46, Kind.U16(), Group.CAPACITY, "Áp cell ở 10%", "Cell voltage at 10%", mV, 1000.0, 5000.0),
        Param("fet_time", 0x30, Kind.U16(), Group.CAPACITY, "Thời gian tắt máy", "Shutdown time", "s", 0.0, 65535.0),
        Param("led_time", 0x31, Kind.U16(), Group.CAPACITY, "Thời gian sáng LED", "LED on time", "s", 0.0, 65535.0),

        // Other information
        Param("cells", 0x2F, Kind.U16(), Group.OTHER, "Số cell nối tiếp", "Cells in series", "S", 3.0, 32.0,
            noteVi = "Phải khớp số cell thật", noteEn = "Must match the real cell count"),
        Param("shunt", 0x2C, Kind.U16(10, 1), Group.OTHER, "Điện trở shunt", "Sense resistor", "mΩ", 0.1, 6553.0,
            noteVi = "Lấy 1 chữ số thập phân", noteEn = "One decimal place"),
        Param("cycles", 0x17, Kind.U16(), Group.OTHER, "Số chu kỳ", "Cycles", "", 0.0, 65535.0),
        Param("serial", 0x16, Kind.U16(), Group.OTHER, "Số serial", "Serial number", "", 0.0, 65535.0,
            noteVi = "Địa chỉ trạm Modbus", noteEn = "Modbus station address"),
        Param("mfg_name", 0xA0, Kind.Text, Group.OTHER, "Nhà sản xuất", "Manufacturer", noteVi = "Tối đa 31 ký tự", noteEn = "31 characters max"),
        Param("model", 0xA1, Kind.Text, Group.OTHER, "Mã BMS", "BMS code"),
        Param("mfg_date", 0x15, Kind.Date, Group.OTHER, "Ngày sản xuất", "Production date"),
        Param("barcode", 0xA2, Kind.Text, Group.OTHER, "Mã vạch", "Barcode", noteVi = "Tối đa 31 ký tự", noteEn = "31 characters max"),
    )

    val byKey: Map<String, Param> = all.associateBy { it.key }
    val registers: List<Int> = all.map { it.reg }.distinct().sorted()

    val basicRows = listOf(
        BasicRow("Quá áp cell", "Cell OV", "mV", "covp", "covp_rel", "covp_delay"),
        BasicRow("Thấp áp cell", "Cell UV", "mV", "cuvp", "cuvp_rel", "cuvp_delay"),
        BasicRow("Quá áp tổng", "Pack OV", "V", "povp", "povp_rel", "povp_delay"),
        BasicRow("Thấp áp tổng", "Pack UV", "V", "puvp", "puvp_rel", "puvp_delay"),
        BasicRow("Sạc quá nhiệt", "Charge OT", "°C", "chgot", "chgot_rel", "chgot_delay"),
        BasicRow("Sạc nhiệt thấp", "Charge UT", "°C", "chgut", "chgut_rel", "chgut_delay"),
        BasicRow("Xả quá nhiệt", "Discharge OT", "°C", "dsgot", "dsgot_rel", "dsgot_delay"),
        BasicRow("Xả nhiệt thấp", "Discharge UT", "°C", "dsgut", "dsgut_rel", "dsgut_delay"),
        BasicRow("Quá dòng sạc", "Charge OC", "A", "chgoc", "chgoc_rel", "chgoc_delay"),
        BasicRow("Quá dòng xả", "Discharge OC", "A", "dsgoc", "dsgoc_rel", "dsgoc_delay"),
    )

    /** Merges all pending edits into new raw register values. Edits sharing a register are applied in turn. */
    fun buildWrites(raw: Map<Int, ByteArray>, edits: Map<String, String>): Map<Int, ByteArray> {
        val out = LinkedHashMap<Int, ByteArray>()
        for ((key, text) in edits) {
            val p = byKey[key] ?: continue
            val base = out[p.reg] ?: raw[p.reg] ?: ByteArray(2)
            out[p.reg] = p.encode(base, text)
        }
        return out
    }
}
