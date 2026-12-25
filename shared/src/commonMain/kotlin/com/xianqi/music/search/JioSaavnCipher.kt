package com.xianqi.music.search

/**
 * Pure Kotlin DES-ECB decoder for JioSaavn `encrypted_media_url` tokens.
 * No platform, JVM, or external cryptography imports.
 */
object JioSaavnCipher {
    private val keyBytes = "38346591".encodeToByteArray()

    private val IP = intArrayOf(
        58, 50, 42, 34, 26, 18, 10, 2, 60, 52, 44, 36, 28, 20, 12, 4,
        62, 54, 46, 38, 30, 22, 14, 6, 64, 56, 48, 40, 32, 24, 16, 8,
        57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3,
        61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7,
    )
    private val FP = intArrayOf(
        40, 8, 48, 16, 56, 24, 64, 32, 39, 7, 47, 15, 55, 23, 63, 31,
        38, 6, 46, 14, 54, 22, 62, 30, 37, 5, 45, 13, 53, 21, 61, 29,
        36, 4, 44, 12, 52, 20, 60, 28, 35, 3, 43, 11, 51, 19, 59, 27,
        34, 2, 42, 10, 50, 18, 58, 26, 33, 1, 41, 9, 49, 17, 57, 25,
    )
    private val E = intArrayOf(
        32, 1, 2, 3, 4, 5, 4, 5, 6, 7, 8, 9,
        8, 9, 10, 11, 12, 13, 12, 13, 14, 15, 16, 17,
        16, 17, 18, 19, 20, 21, 20, 21, 22, 23, 24, 25,
        24, 25, 26, 27, 28, 29, 28, 29, 30, 31, 32, 1,
    )
    private val P = intArrayOf(
        16, 7, 20, 21, 29, 12, 28, 17, 1, 15, 23, 26, 5, 18, 31, 10,
        2, 8, 24, 14, 32, 27, 3, 9, 19, 13, 30, 6, 22, 11, 4, 25,
    )
    private val PC1 = intArrayOf(
        57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18,
        10, 2, 59, 51, 43, 35, 27, 19, 11, 3, 60, 52, 44, 36,
        63, 55, 47, 39, 31, 23, 15, 7, 62, 54, 46, 38, 30, 22,
        14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 28, 20, 12, 4,
    )
    private val PC2 = intArrayOf(
        14, 17, 11, 24, 1, 5, 3, 28, 15, 6, 21, 10, 23, 19, 12, 4,
        26, 8, 16, 7, 27, 20, 13, 2, 41, 52, 31, 37, 47, 55, 30, 40,
        51, 45, 33, 48, 44, 49, 39, 56, 34, 53, 46, 42, 50, 36, 29, 32,
    )
    private val SHIFTS = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)
    private val S = arrayOf(
        intArrayOf(
            14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7,
            0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8,
            4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0,
            15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13,
        ),
        intArrayOf(
            15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10,
            3, 13, 4, 7, 15, 2, 8, 14, 12, 0, 1, 10, 6, 9, 11, 5,
            0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15,
            13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9,
        ),
        intArrayOf(
            10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8,
            13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1,
            13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7,
            1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12,
        ),
        intArrayOf(
            7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15,
            13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9,
            10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4,
            3, 15, 0, 6, 10, 1, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14,
        ),
        intArrayOf(
            2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9,
            14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6,
            4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14,
            11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3,
        ),
        intArrayOf(
            12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11,
            10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8,
            9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6,
            4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13,
        ),
        intArrayOf(
            4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1,
            13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6,
            1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2,
            6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12,
        ),
        intArrayOf(
            13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7,
            1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2,
            7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8,
            2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11,
        ),
    )

    private val decryptSubkeys: Array<IntArray> = buildDecryptSubkeys(keyBytes)

    fun decryptUrl(encryptedMediaUrl: String, prefer320: Boolean = false): String? {
        val cipherBytes = decodeBase64(encryptedMediaUrl) ?: return null
        if (cipherBytes.isEmpty() || cipherBytes.size % 8 != 0) return null
        val plain = decryptEcb(cipherBytes)
        val unpadded = stripPkcs5Padding(plain) ?: return null
        val raw = unpadded.decodeToString().trim()
        return normalizeStreamUrl(raw, prefer320)
    }

    internal fun normalizeStreamUrl(raw: String, prefer320: Boolean): String? {
        val upgraded = when {
            raw.startsWith("https://") -> raw
            raw.startsWith("http://") -> "https://" + raw.removePrefix("http://")
            else -> return null
        }
        val adjusted = upgraded.replace("_96.mp4", if (prefer320) "_320.mp4" else "_160.mp4")
        val authority = adjusted.removePrefix("https://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        if (authority.isEmpty() || '@' in authority) return null
        val host = authority.substringBefore(':').lowercase()
        if (!host.endsWith(".saavncdn.com") || host.length <= ".saavncdn.com".length) return null
        return adjusted
    }

    private fun buildDecryptSubkeys(key: ByteArray): Array<IntArray> {
        val kBits = permute(bytesToBits(key), PC1)
        val c = kBits.copyOfRange(0, 28)
        val d = kBits.copyOfRange(28, 56)
        val roundKeys = Array(16) { IntArray(48) }
        for (round in 0 until 16) {
            rotateLeft(c, SHIFTS[round])
            rotateLeft(d, SHIFTS[round])
            val combined = IntArray(56)
            c.copyInto(combined, 0)
            d.copyInto(combined, 28)
            roundKeys[15 - round] = permute(combined, PC2)
        }
        return roundKeys
    }

    private fun decryptEcb(ciphertext: ByteArray): ByteArray {
        val output = ByteArray(ciphertext.size)
        val block = ByteArray(8)
        val preOutput = IntArray(64)
        for (offset in ciphertext.indices step 8) {
            ciphertext.copyInto(block, 0, offset, offset + 8)
            val permuted = permute(bytesToBits(block), IP)
            var left = permuted.copyOfRange(0, 32)
            var right = permuted.copyOfRange(32, 64)
            for (subkey in decryptSubkeys) {
                val expanded = permute(right, E)
                val sOut = IntArray(32)
                for (box in 0 until 8) {
                    val base = box * 6
                    val b0 = expanded[base] xor subkey[base]
                    val b1 = expanded[base + 1] xor subkey[base + 1]
                    val b2 = expanded[base + 2] xor subkey[base + 2]
                    val b3 = expanded[base + 3] xor subkey[base + 3]
                    val b4 = expanded[base + 4] xor subkey[base + 4]
                    val b5 = expanded[base + 5] xor subkey[base + 5]
                    val row = (b0 shl 1) or b5
                    val col = (b1 shl 3) or (b2 shl 2) or (b3 shl 1) or b4
                    val value = S[box][row * 16 + col]
                    val outBase = box * 4
                    sOut[outBase] = (value ushr 3) and 1
                    sOut[outBase + 1] = (value ushr 2) and 1
                    sOut[outBase + 2] = (value ushr 1) and 1
                    sOut[outBase + 3] = value and 1
                }
                val f = permute(sOut, P)
                val nextRight = IntArray(32) { i -> left[i] xor f[i] }
                left = right
                right = nextRight
            }
            right.copyInto(preOutput, 0)
            left.copyInto(preOutput, 32)
            val finalBits = permute(preOutput, FP)
            writeBitsToBytes(finalBits, output, offset)
        }
        return output
    }

    private fun stripPkcs5Padding(plain: ByteArray): ByteArray? {
        if (plain.isEmpty()) return null
        val pad = plain.last().toInt() and 0xFF
        if (pad !in 1..8 || pad > plain.size) return null
        for (i in plain.size - pad until plain.size) {
            if ((plain[i].toInt() and 0xFF) != pad) return null
        }
        return plain.copyOfRange(0, plain.size - pad)
    }

    private fun permute(input: IntArray, table: IntArray): IntArray =
        IntArray(table.size) { i -> input[table[i] - 1] }

    private fun rotateLeft(bits: IntArray, count: Int) {
        val copy = bits.copyOf()
        for (i in bits.indices) {
            bits[i] = copy[(i + count) % bits.size]
        }
    }

    private fun bytesToBits(bytes: ByteArray): IntArray {
        val bits = IntArray(bytes.size * 8)
        for (i in bytes.indices) {
            val value = bytes[i].toInt() and 0xFF
            for (bit in 0 until 8) {
                bits[i * 8 + bit] = (value ushr (7 - bit)) and 1
            }
        }
        return bits
    }

    private fun writeBitsToBytes(bits: IntArray, dest: ByteArray, destOffset: Int) {
        for (i in 0 until 8) {
            var value = 0
            val base = i * 8
            for (bit in 0 until 8) {
                value = (value shl 1) or bits[base + bit]
            }
            dest[destOffset + i] = value.toByte()
        }
    }

    private fun decodeBase64(input: String): ByteArray? {
        val cleaned = buildString(input.length) {
            for (ch in input) {
                if (!ch.isWhitespace()) append(ch)
            }
        }
        if (cleaned.isEmpty() || cleaned.length % 4 != 0) return null
        val padding = when {
            cleaned.endsWith("==") -> 2
            cleaned.endsWith("=") -> 1
            else -> 0
        }
        val out = ByteArray((cleaned.length / 4) * 3 - padding)
        var outIndex = 0
        for (i in cleaned.indices step 4) {
            val c0 = base64Value(cleaned[i])
            val c1 = base64Value(cleaned[i + 1])
            val c2 = if (cleaned[i + 2] == '=' && i + 4 == cleaned.length) 0 else base64Value(cleaned[i + 2])
            val c3 = if (cleaned[i + 3] == '=' && i + 4 == cleaned.length) 0 else base64Value(cleaned[i + 3])
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return null
            if (cleaned[i + 2] == '=' && cleaned[i + 3] != '=') return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIndex < out.size) out[outIndex++] = (triple ushr 16).toByte()
            if (outIndex < out.size) out[outIndex++] = (triple ushr 8).toByte()
            if (outIndex < out.size) out[outIndex++] = triple.toByte()
        }
        return out
    }

    private fun base64Value(ch: Char): Int = when (ch) {
        in 'A'..'Z' -> ch - 'A'
        in 'a'..'z' -> ch - 'a' + 26
        in '0'..'9' -> ch - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}
