package com.kanz.feature.scan

/**
 * Makes QR codes for "kanz:KZ12345678": version 2 (25 × 25), error correction M, byte mode, up to 26 characters.
 * Written here so no library is needed on iOS. A test reads the result back with ZXing.
 */
object Qr {
    const val SIZE = 25
    private const val DATA = 28; private const val CHECK = 16

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.encodeToByteArray(); require(bytes.size <= 26) { "Text is too long" }
        val bits = ArrayList<Boolean>(DATA * 8)
        fun put(value: Int, count: Int) { for (i in count - 1 downTo 0) bits += value shr i and 1 == 1 }
        put(4, 4); put(bytes.size, 8); bytes.forEach { put(it.toInt() and 0xFF, 8) }
        repeat(minOf(4, DATA * 8 - bits.size)) { bits += false }
        while (bits.size % 8 != 0) bits += false
        var pad = 0xEC; while (bits.size < DATA * 8) { put(pad, 8); pad = pad xor 0xEC xor 0x11 }
        val data = IntArray(DATA) { i -> (0 until 8).fold(0) { v, b -> v shl 1 or (if (bits[i * 8 + b]) 1 else 0) } }
        val all = data + check(data)
        return (0..7).map { draw(all, it) }.minBy(::penalty)
    }

    /** Reed-Solomon remainder in GF(256). */
    private fun check(data: IntArray): IntArray {
        fun mul(a: Int, b: Int): Int { var x = a; var y = b; var r = 0; while (y > 0) { if (y and 1 == 1) r = r xor x; x = x shl 1; if (x and 0x100 != 0) x = x xor 0x11D; y = y shr 1 }; return r }
        var generator = intArrayOf(1); var root = 1
        repeat(CHECK) { generator = IntArray(generator.size + 1) { i -> (generator.getOrElse(i) { 0 }) xor (if (i > 0) mul(generator[i - 1], root) else 0) }; root = mul(root, 2) }
        val rest = data + IntArray(CHECK)
        for (i in data.indices) { val f = rest[i]; if (f != 0) for (j in generator.indices) rest[i + j] = rest[i + j] xor mul(generator[j], f) }
        return rest.copyOfRange(data.size, rest.size)
    }

    private fun draw(words: IntArray, mask: Int): Array<BooleanArray> {
        val m = Array(SIZE) { BooleanArray(SIZE) }; val fixed = Array(SIZE) { BooleanArray(SIZE) }
        fun set(r: Int, c: Int, on: Boolean) { if (r in 0 until SIZE && c in 0 until SIZE) { m[r][c] = on; fixed[r][c] = true } }
        fun finder(r: Int, c: Int) { for (y in -1..7) for (x in -1..7) set(r + y, c + x, (y in 0..6 && (x == 0 || x == 6)) || (x in 0..6 && (y == 0 || y == 6)) || (y in 2..4 && x in 2..4)) }
        finder(0, 0); finder(0, SIZE - 7); finder(SIZE - 7, 0)
        for (i in 8 until SIZE - 8) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        for (y in -2..2) for (x in -2..2) set(18 + y, 18 + x, maxOf(kotlin.math.abs(x), kotlin.math.abs(y)) != 1)
        // Format: level M is 00, then the mask, with 10 check bits.
        var f = mask shl 10; for (i in 14 downTo 10) if (f shr i and 1 == 1) f = f xor (0x537 shl (i - 10))
        val format = (mask shl 10 or f) xor 0x5412
        for (i in 0..14) {
            val on = format shr i and 1 == 1
            when { i < 6 -> set(i, 8, on); i < 8 -> set(i + 1, 8, on); else -> set(SIZE - 15 + i, 8, on) }
            when { i < 8 -> set(8, SIZE - 1 - i, on); i == 8 -> set(8, 7, on); else -> set(8, 14 - i, on) }
        }
        set(SIZE - 8, 8, true)
        var bit = 0; var up = true; var right = SIZE - 1
        while (right > 0) {
            if (right == 6) right--
            for (step in 0 until SIZE) { val r = if (up) SIZE - 1 - step else step
                for (c in intArrayOf(right, right - 1)) if (!fixed[r][c]) {
                    val on = bit < words.size * 8 && words[bit / 8] shr (7 - bit % 8) and 1 == 1; bit++
                    val flip = when (mask) { 0 -> (r + c) % 2 == 0; 1 -> r % 2 == 0; 2 -> c % 3 == 0; 3 -> (r + c) % 3 == 0; 4 -> (r / 2 + c / 3) % 2 == 0; 5 -> r * c % 2 + r * c % 3 == 0; 6 -> (r * c % 2 + r * c % 3) % 2 == 0; else -> ((r + c) % 2 + r * c % 3) % 2 == 0 }
                    m[r][c] = on != flip
                }
            }
            up = !up; right -= 2
        }
        return m
    }

    /** Long runs and big blocks are harder to read. */
    private fun penalty(m: Array<BooleanArray>): Int {
        var score = 0
        for (pass in 0..1) for (a in 0 until SIZE) { var run = 1; for (b in 1..SIZE) { val same = b < SIZE && (if (pass == 0) m[a][b] == m[a][b - 1] else m[b][a] == m[b - 1][a]); if (same) run++ else { if (run >= 5) score += run - 2; run = 1 } } }
        for (r in 0 until SIZE - 1) for (c in 0 until SIZE - 1) if (m[r][c] == m[r][c + 1] && m[r][c] == m[r + 1][c] && m[r][c] == m[r + 1][c + 1]) score += 3
        val dark = m.sumOf { row -> row.count { it } }; score += kotlin.math.abs(dark * 100 / (SIZE * SIZE) - 50) / 5 * 10
        return score
    }
}
