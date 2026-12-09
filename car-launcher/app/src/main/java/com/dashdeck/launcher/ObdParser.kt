package com.dashdeck.launcher

/**
 * Turns ELM327 replies into numbers. Pure Kotlin so it can be unit tested.
 * Formulas are the standard SAE J1979 mode 01 PIDs.
 */
object ObdParser {
    private val HEX = Regex("[0-9A-F]*")
    private val VOLTS = Regex("(\\d{1,2}(?:\\.\\d{1,2})?)\\s*V")

    /** Data bytes after "41 <pid>" in a reply, or null for NO DATA, errors and junk. */
    fun data(raw: String, pid: String): IntArray? {
        val prefix = "41" + pid.uppercase()
        for (line in raw.split('\r', '\n')) {
            val clean = line.replace(" ", "").trim().uppercase()
            if (clean.isEmpty() || !HEX.matches(clean)) continue
            val at = clean.indexOf(prefix)
            if (at < 0) continue
            val hex = clean.substring(at + prefix.length)
            if (hex.length < 2) continue
            return IntArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16) }
        }
        return null
    }

    /** km/h */
    fun speed(raw: String): Int? = data(raw, "0D")?.getOrNull(0)

    fun rpm(raw: String): Int? = data(raw, "0C")?.takeIf { it.size >= 2 }?.let { (it[0] * 256 + it[1]) / 4 }

    /** °C, for coolant (05) and intake air (0F) */
    fun temperature(raw: String, pid: String): Int? = data(raw, pid)?.getOrNull(0)?.minus(40)

    /** 0-100 %, for throttle (11) and engine load (04) */
    fun percent(raw: String, pid: String): Int? =
        data(raw, pid)?.getOrNull(0)?.let { Math.round(it * 100f / 255f) }

    /** Battery voltage from the adapter's ATRV command, e.g. "12.6V". */
    fun voltage(raw: String): Double? =
        VOLTS.find(raw.uppercase())?.groupValues?.get(1)?.toDoubleOrNull()

    /** True when the car's computer didn't answer at all. */
    fun noCar(raw: String): Boolean {
        val r = raw.uppercase()
        return "UNABLE TO CONNECT" in r || "CAN ERROR" in r || "BUS INIT" in r && "ERROR" in r
    }
}
