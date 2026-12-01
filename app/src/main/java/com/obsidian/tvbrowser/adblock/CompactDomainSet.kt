package com.obsidian.tvbrowser.adblock

/**
 * Memory-compact open-addressing 64-bit hash set for domain rules.
 * Stores 64-bit mixed hashes in a single primitive [LongArray] (~12 bytes per domain instead of
 * ~120+ bytes for String + HashMap.Node), allowing 500,000+ domain lists to run in ~8 MB RAM.
 */
class CompactDomainSet private constructor(
    private val table: LongArray,
    val size: Int
) {
    val isEmpty: Boolean
        get() = size == 0

    fun contains(domain: String): Boolean {
        if (size == 0 || domain.isEmpty()) return false
        return containsHash(hashSegment(domain, 0, domain.length))
    }

    /**
     * Checks [host] and every parent domain label (e.g. a.b.c -> a.b.c, b.c, c)
     * with zero String allocations.
     */
    fun matchesHost(host: String): Boolean {
        if (size == 0 || host.isEmpty()) return false
        val len = host.length
        var start = 0
        while (start < len) {
            if (containsHash(hashSegment(host, start, len))) return true
            val dot = host.indexOf('.', start)
            if (dot < 0 || dot + 1 >= len) break
            start = dot + 1
        }
        return false
    }

    private fun containsHash(hash: Long): Boolean {
        val mask = table.size - 1
        var idx = (hash.toInt() xor (hash ushr 32).toInt()) and mask
        while (true) {
            val slot = table[idx]
            if (slot == 0L) return false
            if (slot == hash) return true
            idx = (idx + 1) and mask
        }
    }

    class Builder(initialCapacity: Int = 1024) {
        private var table: LongArray
        private var threshold: Int
        var size: Int = 0
            private set

        init {
            val cap = nextPowerOfTwo(initialCapacity.coerceAtLeast(16))
            table = LongArray(cap)
            threshold = (cap * 0.70f).toInt()
        }

        fun add(domain: String) {
            if (domain.isEmpty()) return
            addHash(hashSegment(domain, 0, domain.length))
        }

        private fun addHash(hash: Long) {
            if (size >= threshold) {
                rehash(table.size shl 1)
            }
            val mask = table.size - 1
            var idx = (hash.toInt() xor (hash ushr 32).toInt()) and mask
            while (true) {
                val slot = table[idx]
                if (slot == 0L) {
                    table[idx] = hash
                    size++
                    return
                }
                if (slot == hash) return
                idx = (idx + 1) and mask
            }
        }

        private fun rehash(newCapacity: Int) {
            val newTable = LongArray(newCapacity)
            val mask = newCapacity - 1
            for (h in table) {
                if (h == 0L) continue
                var idx = (h.toInt() xor (h ushr 32).toInt()) and mask
                while (newTable[idx] != 0L) {
                    idx = (idx + 1) and mask
                }
                newTable[idx] = h
            }
            table = newTable
            threshold = (newCapacity * 0.70f).toInt()
        }

        fun build(): CompactDomainSet {
            if (size == 0) return EMPTY
            return CompactDomainSet(table, size)
        }
    }

    companion object {
        val EMPTY = CompactDomainSet(LongArray(0), 0)

        private const val FNV_OFFSET_BASIS = -3750763034362895579L // 0xcbf29ce484222325
        private const val FNV_PRIME = 1099511628211L

        /**
         * Computes a non-zero 64-bit FNV-1a + SplitMix64 mixed hash over [str][start..end)
         * with inline ASCII lowercasing.
         */
        fun hashSegment(str: String, start: Int, end: Int): Long {
            var h = FNV_OFFSET_BASIS
            for (i in start until end) {
                var c = str[i].code
                if (c in 65..90) c += 32 // ASCII A..Z -> a..z
                h = h xor c.toLong()
                h *= FNV_PRIME
            }
            // SplitMix64 avalanche mix
            h = (h xor (h ushr 30)) * -4658895280553007687L // 0xbf58476d1ce4e5b9
            h = (h xor (h ushr 27)) * -7723592293110705685L // 0x94d049bb133111eb
            h = h xor (h ushr 31)
            return if (h == 0L) 1L else h
        }

        private fun nextPowerOfTwo(v: Int): Int {
            var x = v - 1
            x = x or (x ushr 1)
            x = x or (x ushr 2)
            x = x or (x ushr 4)
            x = x or (x ushr 8)
            x = x or (x ushr 16)
            return (x + 1).coerceAtLeast(16)
        }
    }
}
