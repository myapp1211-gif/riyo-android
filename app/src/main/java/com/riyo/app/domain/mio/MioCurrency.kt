package com.riyo.app.domain.mio

/**
 * MIO M-A (owner Q8 A, 2026-10-23): INR-first, with a currency notion from day one.
 *
 * Only INR is parsed and counted. Any other currency is DETECTED (not parsed into a figure that could be added to rupees) so
 * that the alert is kept as "not counted" instead of silently vanishing or, worse, being read as rupees. No conversion, ever.
 * A missing currency is never invented: [CurrencyReading.NotStated] is a real value.
 */
enum class MioCurrency(val code: String) { INR("INR") }

sealed interface CurrencyReading {
    /** The text states rupees (₹, Rs, INR). */
    data object Inr : CurrencyReading
    /** The text states another currency; [label] is what the text said ("USD", "EUR", "$"). Never counted, never converted. */
    data class Unsupported(val label: String, val amount: Double?) : CurrencyReading
    /** The text states no currency at all. */
    data object NotStated : CurrencyReading
}

object CurrencyDetector {
    private val opts = setOf(RegexOption.IGNORE_CASE)
    private const val NUM = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""

    /** A foreign symbol or code next to a number, before or after it: "$500", "USD 500", "US$ 12.50", "€40", "500 EUR". */
    private val BEFORE = Regex("""(?:(US\$|\$|€|£|¥)|\b(USD|EUR|GBP|AED|SGD|AUD|CAD|JPY|CHF|CNY|SAR|QAR|HKD|NZD|THB|MYR)\b)\s?$NUM""", opts)
    private val AFTER = Regex("""\b$NUM\s?(USD|EUR|GBP|AED|SGD|AUD|CAD|JPY|CHF|CNY|SAR|QAR|HKD|NZD|THB|MYR)\b""", opts)
    private val INR = Regex("""(?:₹|\bRs\.?|\bINR)\s?[0-9]""", opts)

    /** The first non-INR amount in [text], or null when there is none. */
    fun foreign(text: String): CurrencyReading.Unsupported? {
        BEFORE.find(text)?.let { m ->
            val label = (m.groupValues[1].ifEmpty { m.groupValues[2] }).uppercase()
            return CurrencyReading.Unsupported(label, m.groupValues[3].replace(",", "").toDoubleOrNull())
        }
        AFTER.find(text)?.let { m ->
            return CurrencyReading.Unsupported(m.groupValues[2].uppercase(), m.groupValues[1].replace(",", "").toDoubleOrNull())
        }
        return null
    }

    fun states(text: String): CurrencyReading = when {
        INR.containsMatchIn(text) -> CurrencyReading.Inr
        else -> foreign(text) ?: CurrencyReading.NotStated
    }
}
