package me.rerere.rikkahub.utils

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.Inflater

/**
 * CharX 的 .jpeg 导出其实是"JPEG 图像 + 追加的 zip"。zip 的中央目录偏移是相对 zip 起点算的，
 * 所以必须用 EOCD 反推起点：base = eocdPos - cdSize - cdOffset。
 */
class CharxJpegArchive private constructor(
    private val file: File,
    private val zipBase: Long,
    val entries: Map<String, CharxEntry>,
) {
    /** 判据是包里有没有 card.json：JPEG 追加 zip 和纯 zip 两种形态都能命中 */
    val isCharx: Boolean get() = entries.containsKey(CARD_JSON)

    data class CharxEntry(
        val name: String,
        val localHeaderOffset: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val method: Int,
    )

    fun read(name: String): ByteArray? {
        val entry = entries[name] ?: return null
        if (entry.uncompressedSize > MAX_ENTRY_BYTES) return null
        if (entry.compressedSize < 0 || entry.compressedSize > MAX_ENTRY_BYTES) return null
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(zipBase + entry.localHeaderOffset)
                val header = ByteArray(30)
                raf.readFully(header)
                val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                if (buffer.getInt(0) != LOCAL_HEADER_SIGNATURE) return null
                val nameLength = buffer.getShort(26).toInt() and 0xFFFF
                val extraLength = buffer.getShort(28).toInt() and 0xFFFF
                raf.seek(zipBase + entry.localHeaderOffset + 30 + nameLength + extraLength)
                val raw = ByteArray(entry.compressedSize.toInt())
                raf.readFully(raw)
                if (entry.method == METHOD_STORED) raw else inflate(raw, entry.uncompressedSize.toInt())
            }
        }.getOrNull()
    }

    private fun inflate(raw: ByteArray, expected: Int): ByteArray {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(raw)
            val out = ByteArray(expected)
            var written = 0
            while (!inflater.finished() && written < out.size) {
                val count = inflater.inflate(out, written, out.size - written)
                if (count == 0 && inflater.needsInput()) break
                written += count
            }
            out.copyOf(written)
        } finally {
            inflater.end()
        }
    }

    companion object {
        private const val EOCD_SIGNATURE = 0x06054b50
        private const val CD_SIGNATURE = 0x02014b50
        private const val LOCAL_HEADER_SIGNATURE = 0x04034b50
        private const val METHOD_STORED = 0
        private const val MAX_ENTRY_BYTES = 64 * 1024 * 1024
        // 正常卡的中央目录只有几十 KB，损坏包声明几百 MB 时不能照着分配
        private const val MAX_CENTRAL_DIRECTORY_BYTES = 16L * 1024 * 1024
        private const val TAIL_SCAN_BYTES = 66000
        private const val CARD_JSON = "card.json"

        internal fun isPlausibleCentralDirectorySize(cdSize: Long, eocdAbsolute: Long): Boolean =
            cdSize > 0L && cdSize <= MAX_CENTRAL_DIRECTORY_BYTES && cdSize <= eocdAbsolute

        fun open(file: File): CharxJpegArchive? {
            if (!file.isFile) return null
            val size = file.length()
            if (size < 22) return null
            return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    val tailLength = minOf(size, TAIL_SCAN_BYTES.toLong()).toInt()
                    val tail = ByteArray(tailLength)
                    raf.seek(size - tailLength)
                    raf.readFully(tail)
                    val eocdIndex = findLastSignature(tail, EOCD_SIGNATURE)
                    if (eocdIndex < 0) return null
                    val eocdAbsolute = size - tailLength + eocdIndex
                    val eocd = ByteArray(22)
                    raf.seek(eocdAbsolute)
                    raf.readFully(eocd)
                    val eocdBuffer = ByteBuffer.wrap(eocd).order(ByteOrder.LITTLE_ENDIAN)
                    val cdSize = eocdBuffer.getInt(12).toLong() and 0xFFFFFFFFL
                    val cdOffset = eocdBuffer.getInt(16).toLong() and 0xFFFFFFFFL
                    if (!isPlausibleCentralDirectorySize(cdSize, eocdAbsolute)) return null
                    val zipBase = eocdAbsolute - cdSize - cdOffset
                    if (zipBase < 0) return null

                    val cd = ByteArray(cdSize.toInt())
                    raf.seek(zipBase + cdOffset)
                    raf.readFully(cd)
                    val entries = linkedMapOf<String, CharxEntry>()
                    val buffer = ByteBuffer.wrap(cd).order(ByteOrder.LITTLE_ENDIAN)
                    var cursor = 0
                    while (cursor + 46 <= cd.size) {
                        if (buffer.getInt(cursor) != CD_SIGNATURE) break
                        val method = buffer.getShort(cursor + 10).toInt() and 0xFFFF
                        val compressed = buffer.getInt(cursor + 20).toLong() and 0xFFFFFFFFL
                        val uncompressed = buffer.getInt(cursor + 24).toLong() and 0xFFFFFFFFL
                        val nameLength = buffer.getShort(cursor + 28).toInt() and 0xFFFF
                        val extraLength = buffer.getShort(cursor + 30).toInt() and 0xFFFF
                        val commentLength = buffer.getShort(cursor + 32).toInt() and 0xFFFF
                        val localOffset = buffer.getInt(cursor + 42).toLong() and 0xFFFFFFFFL
                        val nameStart = cursor + 46
                        if (nameStart + nameLength > cd.size) break
                        val name = String(cd, nameStart, nameLength, Charsets.UTF_8)
                        entries[name] = CharxEntry(
                            name = name,
                            localHeaderOffset = localOffset,
                            compressedSize = compressed,
                            uncompressedSize = uncompressed,
                            method = method,
                        )
                        cursor = nameStart + nameLength + extraLength + commentLength
                    }
                    if (entries.isEmpty()) return null
                    CharxJpegArchive(file, zipBase, entries)
                }
            }.getOrNull()
        }

        private fun findLastSignature(bytes: ByteArray, signature: Int): Int {
            val b0 = (signature and 0xFF).toByte()
            val b1 = ((signature shr 8) and 0xFF).toByte()
            val b2 = ((signature shr 16) and 0xFF).toByte()
            val b3 = ((signature shr 24) and 0xFF).toByte()
            for (index in bytes.size - 4 downTo 0) {
                if (bytes[index] == b0 && bytes[index + 1] == b1 && bytes[index + 2] == b2 && bytes[index + 3] == b3) {
                    return index
                }
            }
            return -1
        }
    }
}
