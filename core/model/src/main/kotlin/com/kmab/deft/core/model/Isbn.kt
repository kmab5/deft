package com.kmab.deft.core.model

import java.util.Locale

@Suppress("MagicNumber")
fun canonicalIsbn(raw: String?): String? {
    val digits = raw.orEmpty().trim().removeSurrounding("=\"", "\"")
    val value = digits.replace("-", "").replace(" ", "").uppercase(Locale.ROOT)
    val prefix =
        when {
            value.matches(Regex("[0-9]{9}[0-9X]")) -> {
                val sum = value.mapIndexed { i, c -> (10 - i) * (c.digitToIntOrNull() ?: 10) }.sum()
                ("978" + value.take(9)).takeIf { sum % 11 == 0 }
            }
            value.matches(Regex("97[89][0-9]{10}")) -> value.dropLast(1)
            else -> null
        } ?: return null
    val weighted = prefix.mapIndexed { i, c -> c.digitToInt() * if (i % 2 == 0) 1 else 3 }.sum()
    val canonical = prefix + ((10 - weighted % 10) % 10)
    return canonical.takeIf { value.length == 10 || value == canonical }
}
