package vn.bms.app.protocol

/**
 * JBD (Jiabaida / Xiaoxiang) BMS protocol.
 * Frame:  DD | A5 (read) / 5A (write) | reg | len | data... | csum_hi | csum_lo | 77
 * Reply:  DD | reg | status | len | data... | csum_hi | csum_lo | 77
 * Checksum = 0x10000 - sum(reg/status, len, data) (16 bit, big endian).
 */
object Jbd {
    const val START: Int = 0xDD
    const val END: Int = 0x77
    const val READ: Int = 0xA5
    const val WRITE: Int = 0x5A

    const val CMD_BASIC = 0x03
    const val CMD_CELLS = 0x04
    const val CMD_HWVER = 0x05
    const val REG_ENTER_FACTORY = 0x00
    const val REG_EXIT_FACTORY = 0x01
    const val REG_PASSWORD = 0x06
    const val REG_ERROR_COUNTS = 0xAA
    const val REG_CAPACITY = 0xE0
    const val REG_MOSFET = 0xE1
    const val REG_RESET = 0xE3

    val ENTER_FACTORY = byteArrayOf(0x56, 0x78)
    /** Exit and save: the exit JBD documents for a parameter write session (also clears 0xAA counters). */
    val EXIT_SAVE = byteArrayOf(0x28, 0x28)
    /** Exit without save, used after read-only sessions. */
    val EXIT_NO_SAVE = byteArrayOf(0x00, 0x00)

    fun checksum(first: Int, data: ByteArray): Int {
        var sum = (first and 0xFF) + (data.size and 0xFF)
        for (b in data) sum += b.toInt() and 0xFF
        return (0x10000 - sum) and 0xFFFF
    }

    fun frame(reg: Int, data: ByteArray = ByteArray(0), write: Boolean = false): ByteArray {
        val cs = checksum(reg, data)
        val out = ByteArray(data.size + 7)
        out[0] = START.toByte()
        out[1] = (if (write) WRITE else READ).toByte()
        out[2] = reg.toByte()
        out[3] = data.size.toByte()
        data.copyInto(out, 4)
        out[4 + data.size] = (cs shr 8).toByte()
        out[5 + data.size] = cs.toByte()
        out[6 + data.size] = END.toByte()
        return out
    }

    fun u16(d: ByteArray, i: Int): Int = ((d[i].toInt() and 0xFF) shl 8) or (d[i + 1].toInt() and 0xFF)
    fun s16(d: ByteArray, i: Int): Int = u16(d, i).let { if (it > 32767) it - 65536 else it }
    fun be16(v: Int): ByteArray = byteArrayOf((v shr 8).toByte(), v.toByte())

    fun hex(b: ByteArray): String = b.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}

data class Reply(val reg: Int, val status: Int, val data: ByteArray, val checksumOk: Boolean, val raw: ByteArray) {
    val ok: Boolean get() = status == 0
}

/** Rebuilds frames that arrive split over several BLE notifications (20 byte MTU). */
class Reassembler {
    private val buf = ArrayList<Byte>()

    fun feed(bytes: ByteArray): List<Reply> {
        for (b in bytes) buf.add(b)
        val out = ArrayList<Reply>()
        while (true) {
            val start = buf.indexOfFirst { (it.toInt() and 0xFF) == Jbd.START }
            if (start < 0) { buf.clear(); return out }
            if (start > 0) repeat(start) { buf.removeAt(0) }
            if (buf.size < 4) return out
            val len = buf[3].toInt() and 0xFF
            val total = len + 7
            if (buf.size < total) return out
            val f = ByteArray(total) { buf[it] }
            repeat(total) { buf.removeAt(0) }
            if ((f[total - 1].toInt() and 0xFF) != Jbd.END) continue
            val data = f.copyOfRange(4, 4 + len)
            val cs = Jbd.checksum(f[2].toInt() and 0xFF, data)
            val got = Jbd.u16(f, 4 + len)
            out.add(Reply(f[1].toInt() and 0xFF, f[2].toInt() and 0xFF, data, cs == got, f))
        }
    }

    fun clear() = buf.clear()
}

data class BasicInfo(
    val voltage: Double,
    val current: Double,
    val remainAh: Double,
    val fullAh: Double,
    val cycles: Int,
    val mfgDate: String,
    val balanceBits: Long,
    val protection: Int,
    val swVersion: String,
    val soc: Int,
    val fet: Int,
    val cellCount: Int,
    val temps: List<Double>,
) {
    val charging: Boolean get() = current > 0.05
    val discharging: Boolean get() = current < -0.05
    val chargeOn: Boolean get() = (fet and 1) != 0
    val dischargeOn: Boolean get() = (fet and 2) != 0
    val power: Double get() = voltage * current
    fun balancing(cell: Int): Boolean = ((balanceBits shr cell) and 1L) == 1L
}

object Parse {
    fun basic(d: ByteArray): BasicInfo {
        require(d.size >= 23) { "basic info too short: ${d.size}" }
        val date = Jbd.u16(d, 10)
        val ntc = d[22].toInt() and 0xFF
        val temps = (0 until ntc).filter { 23 + 2 * it + 1 < d.size }
            .map { (Jbd.u16(d, 23 + 2 * it) - 2731) / 10.0 }
        // Newer firmware may add a tail with 0x88 marker switching current/capacity scale to /10.
        val tailAt = 23 + 2 * ntc
        val scale = if (d.size > tailAt && (d[tailAt].toInt() and 0xFF) == 0x88) 10.0 else 100.0
        val ver = d[18].toInt() and 0xFF
        return BasicInfo(
            voltage = Jbd.u16(d, 0) / 100.0,
            current = Jbd.s16(d, 2) / scale,
            remainAh = Jbd.u16(d, 4) / scale,
            fullAh = Jbd.u16(d, 6) / scale,
            cycles = Jbd.u16(d, 8),
            mfgDate = dateString(date),
            balanceBits = Jbd.u16(d, 12).toLong() or (Jbd.u16(d, 14).toLong() shl 16),
            protection = Jbd.u16(d, 16),
            swVersion = "${ver shr 4}.${ver and 15}",
            soc = d[19].toInt() and 0xFF,
            fet = d[20].toInt() and 0xFF,
            cellCount = d[21].toInt() and 0xFF,
            temps = temps,
        )
    }

    fun cells(d: ByteArray): List<Int> = (0 until d.size / 2).map { Jbd.u16(d, 2 * it) }

    fun text(d: ByteArray): String {
        if (d.isEmpty()) return ""
        // Many firmwares put the string length in the first byte.
        val body = if ((d[0].toInt() and 0xFF) == d.size - 1) d.copyOfRange(1, d.size) else d
        return String(body, Charsets.US_ASCII).trim { it <= ' ' }
    }

    fun dateString(v: Int): String =
        "%02d/%02d/%04d".format(v and 31, (v shr 5) and 15, 2000 + (v shr 9))

    fun packDate(day: Int, month: Int, year: Int): Int = ((year - 2000) shl 9) or (month shl 5) or day
}

/** Protection status bits of register 0x03 (offset 16). */
object Protection {
    val vi = listOf(
        "Quá áp cell", "Thấp áp cell", "Quá áp tổng", "Thấp áp tổng",
        "Quá nhiệt khi sạc", "Nhiệt độ thấp khi sạc", "Quá nhiệt khi xả", "Nhiệt độ thấp khi xả",
        "Quá dòng sạc", "Quá dòng xả", "Ngắn mạch", "Lỗi chip đo", "Khoá MOS bằng phần mềm",
    )
    val en = listOf(
        "Cell over-voltage", "Cell under-voltage", "Pack over-voltage", "Pack under-voltage",
        "Charge over-temp", "Charge under-temp", "Discharge over-temp", "Discharge under-temp",
        "Charge over-current", "Discharge over-current", "Short circuit", "Front-end IC error", "MOS software lock",
    )
    fun active(bits: Int, vietnamese: Boolean): List<String> =
        (if (vietnamese) vi else en).filterIndexed { i, _ -> (bits and (1 shl i)) != 0 }
}

/** Protection event counters, register 0xAA (read in factory mode). */
object ErrorCounts {
    val vi = listOf("Ngắn mạch", "Quá dòng sạc", "Quá dòng xả", "Quá áp cell", "Thấp áp cell",
        "Quá nhiệt sạc", "Nhiệt thấp sạc", "Quá nhiệt xả", "Nhiệt thấp xả", "Quá áp tổng", "Thấp áp tổng")
    val en = listOf("Short circuit", "Charge OC", "Discharge OC", "Cell OV", "Cell UV",
        "Charge OT", "Charge UT", "Discharge OT", "Discharge UT", "Pack OV", "Pack UV")
    fun parse(d: ByteArray): List<Int> = (0 until minOf(d.size / 2, vi.size)).map { Jbd.u16(d, 2 * it) }
}
