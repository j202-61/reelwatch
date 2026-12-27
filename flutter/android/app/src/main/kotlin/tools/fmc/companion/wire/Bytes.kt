package tools.fmc.companion.wire

import java.io.ByteArrayOutputStream

fun ByteArray.u8(index: Int): Int = this[index].toInt() and 0xFF
fun ByteArray.le16(index: Int): Int = u8(index) or (u8(index + 1) shl 8)
fun ByteArray.le32(index: Int): Long =
    le16(index).toLong() or (le16(index + 2).toLong() shl 16)
fun ByteArray.be16(index: Int): Int = (u8(index) shl 8) or u8(index + 1)
fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

fun hexOrNull(value: String): ByteArray? {
    if (value.length % 2 != 0) return null
    return ByteArray(value.length / 2) { index ->
        val high = Character.digit(value[2 * index], 16)
        val low = Character.digit(value[2 * index + 1], 16)
        if (high < 0 || low < 0) return null
        ((high shl 4) or low).toByte()
    }
}

fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

class Buf {
    private val out = ByteArrayOutputStream()
    fun u8(value: Int) = apply { out.write(value) }
    fun le16(value: Int) = apply { out.write(value); out.write(value shr 8) }
    fun le32(value: Long) = apply { le16(value.toInt()); le16((value shr 16).toInt()) }
    fun be16(value: Int) = apply { out.write(value shr 8); out.write(value) }
    fun add(value: ByteArray) = apply { out.write(value) }
    fun build(): ByteArray = out.toByteArray()
}

fun buf(block: Buf.() -> Unit): ByteArray = Buf().apply(block).build()
