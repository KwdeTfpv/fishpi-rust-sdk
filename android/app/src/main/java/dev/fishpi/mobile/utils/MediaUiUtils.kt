package dev.fishpi.mobile.utils

internal fun adaptiveImageBoxSize(
    imageWidth: Int,
    imageHeight: Int,
    maxWidth: Int,
    maxHeight: Int,
    minHeight: Int,
    fallbackWidth: Int,
    fallbackHeight: Int,
): Pair<Int, Int> {
    if (imageWidth <= 0 || imageHeight <= 0) {
        return fallbackWidth to fallbackHeight
    }
    val ratio = imageWidth.toFloat() / imageHeight.toFloat()
    var width = maxWidth
    var height = (width / ratio).toInt().coerceAtLeast(1)
    if (height > maxHeight) {
        height = maxHeight
        width = (height * ratio).toInt().coerceAtLeast(1).coerceAtMost(maxWidth)
    }
    if (height < minHeight) {
        height = minHeight
        width = (height * ratio).toInt().coerceAtLeast(1).coerceAtMost(maxWidth)
    }
    return width to height
}
