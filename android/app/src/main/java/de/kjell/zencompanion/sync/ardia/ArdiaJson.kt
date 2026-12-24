package de.kjell.zencompanion.sync.ardia

import org.json.JSONArray
import org.json.JSONObject

/**
 * A JSON value of an Ardia record: null, Boolean, Double, String, List or Map.
 * Records keep every field as read, so an edit never drops one this app
 * doesn't know, and two values compare by content.
 */
typealias ArdiaValue = Any?

internal object ArdiaJson {
    fun read(raw: Any?): ArdiaValue = when (raw) {
        null, JSONObject.NULL -> null
        is Boolean, is String -> raw
        is Number -> raw.toDouble()
        is JSONArray -> List(raw.length()) { read(raw.opt(it)) }
        is JSONObject -> buildMap { for (key in raw.keys()) put(key, read(raw.opt(key))) }
        else -> null
    }

    /** The value as `org.json` writes it. */
    fun raw(value: ArdiaValue): Any = when (value) {
        null -> JSONObject.NULL
        is Double -> when {
            !value.isFinite() -> 0
            value == Math.rint(value) && Math.abs(value) < 9.0e18 -> value.toLong()
            else -> value
        }
        is List<*> -> JSONArray().also { out -> value.forEach { out.put(raw(it)) } }
        is Map<*, *> -> JSONObject().also { out -> value.forEach { (key, inner) -> out.put(key as String, raw(inner)) } }
        else -> value
    }
}

internal fun ArdiaValue.field(key: String): ArdiaValue = (this as? Map<*, *>)?.get(key)
internal val ArdiaValue.string: String? get() = this as? String

/** The string when it holds anything. */
internal val ArdiaValue.text: String? get() = (this as? String)?.takeIf { it.isNotEmpty() }
internal val ArdiaValue.number: Double? get() = (this as? Double)?.takeIf { it.isFinite() }
internal val ArdiaValue.bool: Boolean? get() = this as? Boolean
internal val ArdiaValue.list: List<ArdiaValue>? get() = this as? List<*>
internal val ArdiaValue.isObject: Boolean get() = this is Map<*, *>

/** The object with [key] set to [value], every other field kept. */
@Suppress("UNCHECKED_CAST")
internal fun ArdiaValue.setting(key: String, value: ArdiaValue): ArdiaValue =
    ((this as? Map<String, Any?>) ?: emptyMap()) + (key to value)

/** Fractional positions, as Ardia assigns them. Kotlin orders strings by UTF-16 code units, like the desktop. */
internal object ArdiaOrder {
    private const val DIGITS = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    /**
     * Positions for a list: valid ones that are already in order stay,
     * everything else (null, damaged, out of order) gets a new one between its
     * neighbours.
     */
    fun assignPositions(existing: List<String?>): List<String> {
        val known = existing.map { position ->
            position?.takeIf { text -> text.isNotEmpty() && text.last() != DIGITS[0] && text.all { it in DIGITS } }
        }
        val tails = mutableListOf<Int>()
        val previous = IntArray(known.size) { -1 }
        known.forEachIndexed { index, position ->
            if (position == null) return@forEachIndexed
            var low = 0
            var high = tails.size
            while (low < high) {
                val middle = (low + high) / 2
                if (known[tails[middle]]!! < position) low = middle + 1 else high = middle
            }
            if (low > 0) previous[index] = tails[low - 1]
            if (low == tails.size) tails.add(index) else tails[low] = index
        }
        val kept = mutableSetOf<Int>()
        var at = tails.lastOrNull() ?: -1
        while (at >= 0) {
            kept.add(at)
            at = previous[at]
        }
        val following = arrayOfNulls<String>(known.size)
        var next: String? = null
        for (index in known.indices.reversed()) {
            following[index] = next
            if (index in kept) next = known[index]
        }
        var before = ""
        return known.indices.map { index ->
            before = if (index in kept) known[index]!! else between(before, following[index])
            before
        }
    }

    private fun between(low: String, high: String?): String {
        val head = StringBuilder()
        var a = low
        var b = high
        while (true) {
            b?.let { upper ->
                var shared = 0
                while (shared < upper.length && (a.getOrNull(shared) ?: DIGITS[0]) == upper[shared]) shared++
                if (shared > 0) {
                    head.append(upper, 0, shared)
                    a = a.drop(shared)
                    b = upper.drop(shared)
                }
            }
            val from = a.firstOrNull()?.let(DIGITS::indexOf) ?: 0
            val to = b?.firstOrNull()?.let(DIGITS::indexOf) ?: DIGITS.length
            if (to - from > 1) return head.append(DIGITS[(from + to + 1) / 2]).toString()
            b?.let { if (it.length > 1) return head.append(it[0]).toString() }
            head.append(DIGITS[from])
            a = a.drop(1)
            b = null
        }
    }
}
