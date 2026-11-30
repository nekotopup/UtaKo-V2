package com.utako.app.listentogether

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/** Small protobuf wire codec for the known listen-together envelope and payload fields. */
internal object Wire {
    private const val MAX = 256 * 1024
    private const val MAX_FIELDS = 4096
    data class Field(val number: Int, val wire: Int, val value: Any)

    fun encodeEnvelope(type: String, payload: ByteArray = byteArrayOf(), compressed: Boolean = false): ByteArray =
        Writer().string(1, type).bytes(2, payload).bool(3, compressed).result()

    fun envelope(bytes: ByteArray): Triple<String, ByteArray, Boolean> {
        require(bytes.size <= MAX) { "Frame too large" }
        val fields = parse(bytes)
        val type = str(fields, 1).takeIf { it.matches(Regex("^[a-z][a-z0-9_]{0,63}$")) } ?: error("Invalid message type")
        var payload = this.bytes(fields, 2) ?: byteArrayOf()
        val compressed = bool(fields, 3)
        if (compressed) payload = gunzip(payload)
        require(payload.size <= MAX) { "Payload too large" }
        return Triple(type, payload, compressed)
    }

    fun parse(bytes: ByteArray): List<Field> {
        require(bytes.size <= MAX) { "Protobuf object too large" }
        val r = Reader(bytes); val out = ArrayList<Field>()
        while (!r.done()) {
            require(out.size < MAX_FIELDS) { "Too many protobuf fields" }
            val rawTag = r.varint(); require(rawTag in 8..0xFFFFFFFFL) { "Invalid protobuf field" }; val tag = rawTag.toInt(); val n = tag ushr 3; val w = tag and 7
            require(n > 0) { "Invalid protobuf field" }
            val v: Any = when (w) {
                0 -> r.varint()
                1 -> r.fixed(8)
                2 -> r.lengthDelimited()
                5 -> r.fixed(4)
                else -> error("Unsupported protobuf wire type")
            }
            out += Field(n, w, v)
        }
        return out
    }

    fun str(fs: List<Field>, n: Int, default: String = ""): String =
        fs.firstOrNull { it.number == n }?.let {
            require(it.wire == 2) { "Invalid string wire type" }
            String(it.value as ByteArray, Charsets.UTF_8)
        } ?: default
    fun num(fs: List<Field>, n: Int, default: Long = 0): Long =
        fs.firstOrNull { it.number == n }?.let { require(it.wire == 0) { "Invalid integer wire type" }; it.value as Long } ?: default
    fun bool(fs: List<Field>, n: Int): Boolean = num(fs, n) != 0L
    fun float(fs: List<Field>, n: Int, default: Float = 0f): Float =
        fs.firstOrNull { it.number == n }?.let { require(it.wire == 5) { "Invalid float wire type" }; java.lang.Float.intBitsToFloat((it.value as Long).toInt()) } ?: default
    fun bytes(fs: List<Field>, n: Int): ByteArray? = fs.firstOrNull { it.number == n }?.let { require(it.wire == 2) { "Invalid bytes wire type" }; it.value as ByteArray }
    fun nested(fs: List<Field>, n: Int): List<Field>? = bytes(fs, n)?.let(::parse)
    fun repeated(fs: List<Field>, n: Int): List<List<Field>> {
        val fields = fs.filter { it.number == n }
        require(fields.size <= 100 && fields.all { it.wire == 2 }) { "Invalid repeated message" }
        return fields.map { parse(it.value as ByteArray) }
    }

    class Writer {
        private val out = ByteArrayOutputStream()
        fun tag(n: Int, w: Int) { require(n in 1..536_870_911 && w in setOf(0, 1, 2, 5)) { "Invalid protobuf tag" }; writeVarint((n.toLong() shl 3) or w.toLong()) }
        fun varintField(n: Int, v: Long): Writer = apply { tag(n, 0); writeVarint(v) }
        fun bool(n: Int, v: Boolean): Writer = apply { if (v) varintField(n, 1) }
        fun float(n: Int, v: Float): Writer = apply { tag(n, 5); fixed32(java.lang.Float.floatToIntBits(v)) }
        fun fixed32(value: Int): Writer = apply { repeat(4) { out.write(value ushr (8 * it)) } }
        fun string(n: Int, v: String): Writer = apply { if (v.isNotEmpty()) bytes(n, v.toByteArray(Charsets.UTF_8)) }
        fun bytes(n: Int, v: ByteArray): Writer = apply { tag(n, 2); writeVarint(v.size.toLong()); out.write(v) }
        fun message(n: Int, block: Writer.() -> Unit): Writer = apply { val w = Writer().apply(block).result(); bytes(n, w) }
        fun result(): ByteArray = out.toByteArray().also { require(it.size <= MAX) { "Encoded message too large" } }
        private fun writeVarint(value: Long) { var v = value; while (v and -128L != 0L) { out.write(((v and 127) or 128).toInt()); v = v ushr 7 }; out.write(v.toInt()) }
    }

    private class Reader(private val b: ByteArray) {
        private var p = 0
        fun done() = p == b.size
        fun varint(): Long { var v = 0L; var shift = 0; while (shift < 64) { require(p < b.size) { "Truncated protobuf" }; val x = b[p++].toInt() and 255; require(shift != 63 || x <= 1) { "Invalid varint" }; v = v or ((x and 127).toLong() shl shift); if (x < 128) return v; shift += 7 }; error("Invalid varint") }
        fun fixed(n: Int): Long { require(p + n <= b.size) { "Truncated protobuf" }; var v = 0L; repeat(n) { v = v or ((b[p++].toLong() and 255) shl (8 * it)) }; return v }
        fun lengthDelimited(): ByteArray { val n = varint(); require(n in 0..MAX.toLong() && n <= b.size - p) { "Invalid protobuf length" }; return b.copyOfRange(p, p + n.toInt()).also { p += n.toInt() } }
    }

    private fun gunzip(bytes: ByteArray): ByteArray {
        require(bytes.size <= MAX) { "Compressed payload too large" }
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(4096); var total = 0
            while (true) { val n = input.read(buf); if (n < 0) break; total += n; require(total <= MAX) { "Decompressed payload too large" }; out.write(buf, 0, n) }
            return out.toByteArray()
        }
    }
}
