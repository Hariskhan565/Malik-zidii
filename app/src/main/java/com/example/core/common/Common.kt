package com.example.core.common

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ApiError(
    val code: String,
    val message: String,
    val details: String? = null
)

object MoneyFormatter {
    private val HUNDRED = BigDecimal(100)

    fun formatPaisa(paisa: Long): String {
        val sign = if (paisa < 0L) "-" else ""
        val abs = kotlin.math.abs(paisa)
        val rupees = abs / 100L
        val rem = abs % 100L
        val nf = NumberFormat.getIntegerInstance(Locale.US)
        return if (rem == 0L) {
            "${sign}PKR ${nf.format(rupees)}"
        } else {
            "${sign}PKR ${nf.format(rupees)}.${rem.toString().padStart(2, '0')}"
        }
    }

    /** Formats integer paisa as a plain editable decimal string without currency symbol or commas (e.g., 12550 -> "125.50", 12500 -> "125"). */
    fun formatPaisaPlain(paisa: Long): String {
        val abs = kotlin.math.abs(paisa)
        val sign = if (paisa < 0L) "-" else ""
        val rupees = abs / 100L
        val rem = abs % 100L
        return if (rem == 0L) "$sign$rupees" else "$sign$rupees.${rem.toString().padStart(2, '0')}"
    }

    /** Formats integer basis points as a plain editable percentage string (e.g., 1799 -> "17.99", 1800 -> "18"). */
    fun formatBpsPlain(bps: Long): String {
        val abs = kotlin.math.abs(bps)
        val sign = if (bps < 0L) "-" else ""
        val whole = abs / 100L
        val rem = abs % 100L
        return if (rem == 0L) "$sign$whole" else "$sign$whole.${rem.toString().padStart(2, '0').trimEnd('0')}"
    }

    /** Exact BigDecimal parsing of PKR rupees text to integer paisa (no floating-point drift). */
    fun parseRupeesToPaisa(input: String): Long? {
        val cleaned = input.trim().replace(",", "")
        if (cleaned.isEmpty()) return null
        val parsed = cleaned.toBigDecimalOrNull() ?: return null
        if (parsed.compareTo(BigDecimal.ZERO) < 0) return null
        return runCatching {
            parsed.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    /** Exact BigDecimal parsing of percentage text (0–100%) to integer basis points (0–10,000 bps). */
    fun parsePercentToBps(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("%", "")
        if (cleaned.isEmpty()) return null
        val parsed = cleaned.toBigDecimalOrNull() ?: return null
        if (parsed.compareTo(BigDecimal.ZERO) < 0 || parsed.compareTo(HUNDRED) > 0) return null
        return runCatching {
            parsed.multiply(HUNDRED).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }
}

object ShopConstants {
    const val OWNER_BOOTSTRAP_EMAIL = "mhariskhan231@gmail.com"
    const val SESSION_TTL_MILLIS = 5 * 60 * 1000L // 5-minute heartbeat TTL
    const val ONLINE_THRESHOLD_MILLIS = 2 * 60 * 1000L
    const val APP_VERSION = "1.0.0"
}

fun <T> emptyStateFlow(): Flow<List<T>> = flowOf(emptyList())
