package ru.skyway.app.model

/**
 * Pure platform-agnostic QR code matrix.
 * Keeps ViewModels and sharing interfaces free of Android Bitmap / Compose ImageBitmap types.
 */
class QrMatrix(
    val width: Int,
    val height: Int,
    private val bits: BooleanArray,
) {
    operator fun get(x: Int, y: Int): Boolean = bits[y * width + x]

    override fun equals(other: Any?): Boolean =
        other is QrMatrix && width == other.width && height == other.height && bits.contentEquals(other.bits)

    override fun hashCode(): Int = 31 * (31 * width + height) + bits.contentHashCode()
}
