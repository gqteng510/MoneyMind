package com.moneymind.app.utils

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

data class CurrencyUnit(
    val code: String,
    val symbol: String,
    val name: String
)

object CurrencyManager {
    private const val PREFS_NAME = "moneymind_currency_prefs"
    private const val KEY_CURRENCY_CODE = "currency_code"

    val supportedCurrencies = listOf(
        CurrencyUnit("USD", "$", "US Dollar"),
        CurrencyUnit("MYR", "RM", "Malaysian Ringgit"),
        CurrencyUnit("SGD", "S$", "Singapore Dollar"),
        CurrencyUnit("EUR", "€", "Euro"),
        CurrencyUnit("GBP", "£", "British Pound"),
        CurrencyUnit("JPY", "¥", "Japanese Yen"),
        CurrencyUnit("CNY", "¥", "Chinese Yuan"),
        CurrencyUnit("IDR", "Rp", "Indonesian Rupiah"),
        CurrencyUnit("THB", "฿", "Thai Baht"),
        CurrencyUnit("AUD", "A$", "Australian Dollar"),
        CurrencyUnit("INR", "₹", "Indian Rupee"),
        CurrencyUnit("KRW", "₩", "South Korean Won")
    )

    var currentCurrency by mutableStateOf(supportedCurrencies.first())
        private set

    val code: String
        get() = currentCurrency.code

    val symbol: String
        get() = currentCurrency.symbol

    fun load(context: Context) {
        val savedCode = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENCY_CODE, "USD")
        setByCode(savedCode)
    }

    fun setCurrency(context: Context, currencyCode: String) {
        setByCode(currencyCode)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CURRENCY_CODE, currentCurrency.code)
            .apply()
    }

    fun setByCode(currencyCode: String?) {
        val match = supportedCurrencies.find {
            it.code.equals(currencyCode?.trim(), ignoreCase = true)
        }
        if (match != null) {
            currentCurrency = match
        }
    }

    fun format(amount: Double, decimals: Int = 2, spaced: Boolean = symbol.length > 1): String {
        val numStr = String.format(Locale.US, "%,.${decimals}f", amount)
        val sep = if (spaced) " " else ""
        return "$symbol$sep$numStr"
    }

    fun formatSigned(amount: Double, isExpense: Boolean): String {
        val sign = if (isExpense) "-" else "+"
        return "$sign${format(amount)}"
    }

    fun formatMasked(prefix: String = ""): String = "$prefix$symbol ••••••"
}
