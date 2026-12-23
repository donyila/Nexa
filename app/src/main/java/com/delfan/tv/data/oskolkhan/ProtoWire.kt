package com.delfan.tv.data.oskolkhan

/**
 * Minimal protobuf wire-format reader.
 *
 * The OskolKhan client uses squareup.wire generated models over protobuf
 * responses. Nexa only needs a small subset of those messages, so this reader
 * decodes protobuf fields directly without adding a runtime dependency.
 */
internal class ProtoReader(private val data: ByteArray) {
    private var pos = 0

    var lastWireType: Int = -1
        private set

    /** Returns the next field number, or -1 at the end of the buffer. */
    fun nextHeader(): Int {
        if (pos >= data.size) return -1
        val tag = readVarint().toInt()
        lastWireType = tag and 7
        return tag ushr 3
    }

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (pos >= data.size) throw IllegalArgumentException("Truncated varint")
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw IllegalArgumentException("Varint is too long")
    }

    fun readInt(): Int = readVarint().toInt()

    fun readBool(): Boolean = readVarint() != 0L

    fun readString(): String = String(readLengthDelimited(), Charsets.UTF_8)

    fun readBytes(): ByteArray = readLengthDelimited()

    fun readFloat(): Float = Float.fromBits(readFixed32())

    private fun readFixed32(): Int {
        if (pos + 4 > data.size) throw IllegalArgumentException("Truncated fixed32")
        val v = (data[pos].toInt() and 0xFF) or
            ((data[pos + 1].toInt() and 0xFF) shl 8) or
            ((data[pos + 2].toInt() and 0xFF) shl 16) or
            ((data[pos + 3].toInt() and 0xFF) shl 24)
        pos += 4
        return v
    }

    private fun readLengthDelimited(): ByteArray {
        val len = readVarint().toInt()
        if (len < 0 || pos + len > data.size) throw IllegalArgumentException("Invalid length")
        val out = data.copyOfRange(pos, pos + len)
        pos += len
        return out
    }

    /** Skips the value of the last header according to its wire type. */
    fun skip() {
        when (lastWireType) {
            0 -> readVarint()
            1 -> {
                if (pos + 8 > data.size) throw IllegalArgumentException("Truncated fixed64")
                pos += 8
            }
            2 -> {
                val len = readVarint().toInt()
                if (len < 0 || pos + len > data.size) throw IllegalArgumentException("Invalid length")
                pos += len
            }
            5 -> readFixed32()
            else -> throw IllegalArgumentException("Unsupported wire type $lastWireType")
        }
    }
}

/** Helpers used by the decoders to stay short and readable. */
internal inline fun protoFields(bytes: ByteArray, onField: (tag: Int, reader: ProtoReader) -> Boolean) {
    val r = ProtoReader(bytes)
    while (true) {
        val tag = r.nextHeader()
        if (tag < 0) return
        val handled = onField(tag, r)
        if (!handled) r.skip()
    }
}
