package vn.bms.app.protocol

/**
 * Board profiles, the same way JBD splits its range: one board family per cell range,
 * several current grades per board. The app matches the hardware name (command 0x05)
 * and then limits what can be set. Add a board by adding one entry here.
 */
data class Grade(val amps: Int, val maxChargeOc: Double, val maxDischargeOc: Double)

data class BoardProfile(
    val id: String,
    val nameVi: String,
    val nameEn: String,
    /** Hardware name prefixes that select this profile (case-insensitive). */
    val match: List<String>,
    val minCells: Int,
    val maxCells: Int,
    val grades: List<Grade>,
    val ntcCount: Int,
    val limited: Boolean,
) {
    fun gradeFor(hwName: String): Grade? =
        grades.firstOrNull { hwName.uppercase().contains("${it.amps}A") } ?: grades.lastOrNull()
}

object Profiles {
    // Over-current limits per grade follow JBD's table style (100A board -> about 120A trip).
    private fun g(a: Int) = Grade(a, a * 1.2, a * 1.2)

    /** Our board A: 3-4S, 40 V MOSFETs. Hardware name prefix is a placeholder until the board is named. */
    val boardA = BoardProfile("A", "Mạch A 3–4S", "Board A 3–4S", listOf("BMSVN-A"), 3, 4,
        listOf(g(100), g(150), g(200), g(300)), 3, limited = true)

    /** Our board B: 6-24S, high-voltage MOSFETs. */
    val boardB = BoardProfile("B", "Mạch B 6–24S", "Board B 6–24S", listOf("BMSVN-B"), 6, 24,
        listOf(g(40), g(60), g(100), g(150), g(200)), 4, limited = true)

    /** Any JBD board not in the list: everything readable and writable, no safety limits. */
    val genericJbd = BoardProfile("JBD", "Mạch JBD", "JBD board", emptyList(), 1, 32, emptyList(), 8, limited = false)

    val all = listOf(boardA, boardB)

    fun match(hwName: String): BoardProfile =
        all.firstOrNull { p -> p.match.any { hwName.uppercase().startsWith(it.uppercase()) } } ?: genericJbd
}
