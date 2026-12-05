package vn.bms.app.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JbdTest {
    private fun hex(s: String) = s.split(" ").filter { it.isNotEmpty() }.map { it.toInt(16).toByte() }.toByteArray()

    @Test fun readFrames() {
        assertEquals("DD A5 03 00 FF FD 77", Jbd.hex(Jbd.frame(0x03)))
        assertEquals("DD A5 04 00 FF FC 77", Jbd.hex(Jbd.frame(0x04)))
    }

    @Test fun writeFramesMatchKnownCaptures() {
        assertEquals("DD 5A 00 02 56 78 FF 30 77", Jbd.hex(Jbd.frame(0x00, Jbd.ENTER_FACTORY, true)))
        assertEquals("DD 5A 01 02 28 28 FF AD 77", Jbd.hex(Jbd.frame(0x01, Jbd.EXIT_SAVE, true)))
        assertEquals("DD 5A E3 02 43 21 FE B7 77", Jbd.hex(Jbd.frame(0xE3, Jbd.be16(0x4321), true)))
    }

    private val basicReply = "DD 03 00 1D 19 D2 FB 24 1D C4 27 10 00 8E 32 52 20 00 00 00 00 00 26 4C 03 14 03 0B BA 0B C7 0B E1 F8 80 77"

    @Test fun reassemblesSplitFrames() {
        val r = Reassembler()
        val all = hex(basicReply)
        assertTrue(r.feed(all.copyOfRange(0, 20)).isEmpty())
        val out = r.feed(all.copyOfRange(20, all.size))
        assertEquals(1, out.size)
        assertEquals(0x03, out[0].reg)
        assertEquals(29, out[0].data.size)
        assertTrue(out[0].checksumOk)
    }

    @Test fun parsesBasicInfo() {
        val data = Reassembler().feed(hex(basicReply)).first().data
        val b = Parse.basic(data)
        assertEquals(66.10, b.voltage, 0.001)
        assertEquals(-12.44, b.current, 0.001)
        assertEquals(76.20, b.remainAh, 0.001)
        assertEquals(100.0, b.fullAh, 0.001)
        assertEquals(142, b.cycles)
        assertEquals("18/02/2025", b.mfgDate)
        assertEquals("2.6", b.swVersion)
        assertTrue(b.balancing(13))
        assertEquals(76, b.soc)
        assertTrue(b.chargeOn && b.dischargeOn)
        assertEquals(20, b.cellCount)
        assertEquals(3, b.temps.size)
        assertEquals(27.1, b.temps[0], 0.01)
    }

    @Test fun temperatureRoundTrip() {
        val p = Params.byKey.getValue("chgot")
        val raw = p.encode(ByteArray(2), "45")
        assertEquals(0x0C6D, Jbd.u16(raw, 0))
        assertEquals("45.0", p.decode(raw))
    }

    @Test fun dischargeCurrentIsStoredNegative() {
        val p = Params.byKey.getValue("dsgoc")
        val raw = p.encode(ByteArray(2), "100")
        assertEquals(0xD8F0, Jbd.u16(raw, 0))
        assertEquals("100.0", p.decode(raw))
    }

    @Test fun sharedRegisterKeepsOtherByte() {
        // 0x3D: high byte = cell UV delay, low byte = cell OV delay
        val cur = byteArrayOf(4, 2)
        val ov = Params.byKey.getValue("covp_delay")
        val uv = Params.byKey.getValue("cuvp_delay")
        assertEquals("2", ov.decode(cur)); assertEquals("4", uv.decode(cur))
        val writes = Params.buildWrites(mapOf(0x3D to cur), mapOf("covp_delay" to "5", "cuvp_delay" to "8"))
        assertEquals("08 05", Jbd.hex(writes.getValue(0x3D)))
    }

    @Test fun hardwareTableFields() {
        val cur = byteArrayOf(0x00, 0x00)
        val sc = Params.byKey.getValue("sc").encode(cur, "44")            // index 2 in byte 0, bits 0-2
        val scd = Params.byKey.getValue("sc_delay").encode(sc, "200")     // index 2 in byte 0, bits 3-4
        val oc2 = Params.byKey.getValue("dsgoc2").encode(scd, "33")       // index 9 in byte 1, bits 0-3
        val dbl = Params.byKey.getValue("double_ocsc").encode(oc2, "1")   // bit 7 of byte 0
        assertEquals("92 09", Jbd.hex(dbl))
        assertEquals("44", Params.byKey.getValue("sc").decode(dbl))
        assertEquals("200", Params.byKey.getValue("sc_delay").decode(dbl))
        assertEquals("33", Params.byKey.getValue("dsgoc2").decode(dbl))
    }

    @Test fun validationRejectsZeroDelay() {
        assertTrue(Params.byKey.getValue("covp_delay").validate("0", true) != null)
        assertEquals(null, Params.byKey.getValue("covp_delay").validate("2", true))
    }

    @Test fun profilesMatch() {
        assertEquals("JBD", Profiles.match("JBD-SP04S034").id)
        assertEquals("B", Profiles.match("BMSVN-B-20S-100A").id)
        assertEquals(100, Profiles.boardB.gradeFor("BMSVN-B-20S-100A")?.amps)
    }

    @Test fun stringRegisters() {
        assertEquals("JBD", Parse.text(byteArrayOf(3, 'J'.code.toByte(), 'B'.code.toByte(), 'D'.code.toByte())))
        assertEquals("03 41 42 43", Jbd.hex(Params.byKey.getValue("mfg_name").encode(ByteArray(0), "ABC")))
    }
}
