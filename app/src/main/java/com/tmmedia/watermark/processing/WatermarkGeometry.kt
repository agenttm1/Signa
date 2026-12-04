package com.tmmedia.watermark.processing

/** Jednostavan pravokutnik u pikselima (neovisan o Android klasama radi lakšeg testiranja). */
data class PxRect(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
}
