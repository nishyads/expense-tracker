package com.kharcha.app.domain

import kotlin.math.abs

/** ₹1,23,456 or ₹1,23,456.50 — Indian digit grouping, paise only when there are any. */
fun rupees(paise: Long, alwaysDecimals: Boolean = false): String {
    val neg = paise < 0
    val p = abs(paise)
    val whole = p / 100
    val frac = p % 100
    val s = groupIndian(whole.toString())
    val dec = if (frac != 0L || alwaysDecimals) "." + frac.toString().padStart(2, '0') else ""
    return (if (neg) "−₹" else "₹") + s + dec
}

/** Rounded to the rupee, for headline numbers. */
fun rupeesShort(paise: Long): String = rupees(Math.round(paise / 100.0) * 100)

private fun groupIndian(digits: String): String {
    if (digits.length <= 3) return digits
    val last3 = digits.takeLast(3)
    val rest = digits.dropLast(3)
    val parts = rest.reversed().chunked(2).map { it.reversed() }.reversed()
    return parts.joinToString(",") + "," + last3
}

/** Parses what the person typed ("1,250.50", "₹ 300") into paise. */
fun parseRupees(text: String): Long? {
    val clean = text.replace("₹", "").replace(",", "").trim()
    if (clean.isEmpty()) return null
    val d = clean.toBigDecimalOrNull() ?: return null
    if (d.signum() < 0) return null
    return d.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
}
