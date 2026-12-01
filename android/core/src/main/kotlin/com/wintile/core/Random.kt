package com.wintile.core

import kotlin.random.Random

// ============================================================
// Utility - Fisher-Yates Shuffle (with optional seed)
// Port of src/utils/shuffle.ts
// ============================================================

/**
 * Seeded pseudo-random number generator (mulberry32).
 * Bit-for-bit port of the TypeScript implementation (Int ops wrap like JS |0).
 */
class Mulberry32(seed: Int) {
    private var state: Int = seed

    fun nextDouble(): Double {
        state += 0x6D2B79F5 // Int overflow wraps, same as (seed + K) | 0
        var t: Int = state
        t = (t xor (t ushr 15)) * (t or 1) // Math.imul == wrapping Int multiply
        t = (t + (t xor (t ushr 7)) * (t or 61)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xFFFF_FFFFL) / 4294967296.0
    }
}

/** Fisher-Yates shuffle with optional seed. Returns a new shuffled list. */
fun <T> shuffleArray(array: List<T>, seed: Int? = null): List<T> {
    val result = array.toMutableList()
    val rng = seed?.let { Mulberry32(it) }

    for (i in result.size - 1 downTo 1) {
        val r = rng?.nextDouble() ?: Random.nextDouble()
        val j = (r * (i + 1)).toInt()
        val tmp = result[i]
        result[i] = result[j]
        result[j] = tmp
    }

    return result
}
