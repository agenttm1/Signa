package com.tmmedia.watermark.ui.components

/**
 * Hrvatska množina za riječ "fotka".
 * Nominativ: 1 fotka, 2 fotke, 5 fotki. Akuzativ: 1 fotku, 2 fotke, 5 fotki.
 */
fun fotkeLabel(n: Int, accusative: Boolean = false): String {
    val mod10 = n % 10
    val mod100 = n % 100
    val word = when {
        mod10 == 1 && mod100 != 11 -> if (accusative) "fotku" else "fotka"
        mod10 in 2..4 && mod100 !in 12..14 -> "fotke"
        else -> "fotki"
    }
    return "$n $word"
}
