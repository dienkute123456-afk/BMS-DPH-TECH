package vn.bms.app.protocol

/**
 * Like JBD's own app, this app works with every board the same way: the cell count and all limits
 * come from the BMS itself. Board families (cell ranges, current grades) are a hardware decision and
 * are not enforced here. The types stay so a profile can be added later if ever needed.
 */
data class Grade(val amps: Int, val maxChargeOc: Double, val maxDischargeOc: Double)

data class BoardProfile(
    val id: String,
    val nameVi: String,
    val nameEn: String,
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
    /** Any board: everything readable and writable, as in the JBD app. */
    val genericJbd = BoardProfile("JBD", "Mạch BMS", "BMS board", emptyList(), 1, 32, emptyList(), 8, limited = false)

    val all: List<BoardProfile> = emptyList()

    fun match(hwName: String): BoardProfile =
        all.firstOrNull { p -> p.match.any { hwName.uppercase().startsWith(it.uppercase()) } } ?: genericJbd
}
