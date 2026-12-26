package de.kjell.zencompanion.sync.ardia

import org.json.JSONArray
import org.json.JSONObject

/**
 * Ardia's hybrid logical clock: `wall.counter.device`, compared as a string.
 * Port of `ArdiaReplica.swift`, like everything in this file.
 */
data class ArdiaClock(val wall: Double = 0.0, val counter: Double = 0.0) {
    /** The clock after one tick, and the stamp it gave. */
    fun tick(now: Double, device: String): Pair<ArdiaClock, String> {
        val time = Math.floor(now).coerceIn(0.0, WALL_MAX)
        val next = when {
            time > wall -> ArdiaClock(time, 0.0)
            counter < COUNTER_MAX -> ArdiaClock(wall, counter + 1)
            wall < WALL_MAX -> ArdiaClock(wall + 1, 0.0)
            else -> this
        }
        return next to "${format(next.wall, WALL_DIGITS)}.${format(next.counter, COUNTER_DIGITS)}.$device"
    }

    fun observe(stamp: String, now: Double): ArdiaClock {
        var (seenWall, seenCounter) = parse(stamp) ?: return this
        if (seenWall > maxOf(0.0, now) + MOST_LEAD) return this
        if (seenCounter > COUNTER_MAX) {
            if (seenWall >= WALL_MAX) {
                seenWall = WALL_MAX
                seenCounter = COUNTER_MAX
            } else {
                seenWall += 1
                seenCounter = 0.0
            }
        }
        val isNewer = seenWall > wall || (seenWall == wall && seenCounter > counter)
        return if (isNewer) ArdiaClock(seenWall, seenCounter) else this
    }

    companion object {
        /** A stamp further ahead than this is not taken in yet. */
        const val MOST_LEAD = 30 * 86_400_000.0
        private const val WALL_DIGITS = 9
        private const val COUNTER_DIGITS = 4
        private const val WALL_MAX = 101_559_956_668_415.0 // 36^9 - 1
        private const val COUNTER_MAX = 1_679_615.0 // 36^4 - 1

        /** True for a stamp that is malformed or too far ahead to take in now. */
        fun mustWait(stamp: String, now: Double): Boolean {
            val (wall, _) = parse(stamp) ?: return true
            return wall - MOST_LEAD > maxOf(0.0, now)
        }

        private fun parse(stamp: String): Pair<Double, Double>? {
            val parts = stamp.split('.')
            if (parts.size < 3 || parts[0].length != WALL_DIGITS || parts[1].length !in COUNTER_DIGITS..12) return null
            return (number(parts[0]) ?: return null) to (number(parts[1]) ?: return null)
        }

        private fun number(text: String): Double? =
            if (text.all { it in '0'..'9' || it in 'a'..'z' }) text.toLongOrNull(36)?.toDouble() else null

        private fun format(value: Double, digits: Int): String = value.toLong().toString(36).padStart(digits, '0')
    }
}

/** [value] null marks a deleted record. */
data class ArdiaRecord(val stamp: String, val value: ArdiaValue, val device: String, val seq: Long) {
    /** Whether this record wins over [other] for the same key. */
    fun supersedes(other: ArdiaRecord): Boolean = when {
        stamp != other.stamp -> stamp > other.stamp
        (value == null) != (other.value == null) -> value == null
        device != other.device -> device > other.device
        else -> seq > other.seq
    }
}

data class ArdiaOp(val key: String, val stamp: String, val value: ArdiaValue)

/**
 * One change file of this device. Its id and number are settled before the
 * first write, so a repeated write is the same file again.
 */
data class ArdiaBatch(val fileId: String, val seq: Long, val at: Double, val ops: List<ArdiaOp>) {
    fun payload(device: String): ByteArray = JSONObject()
        .put("v", 1)
        .put("kind", "log")
        .put("device", device)
        .put("seq", seq)
        .put("at", ArdiaJson.raw(at))
        .put(
            "ops",
            JSONArray().also { out ->
                for (op in ops) out.put(JSONObject().put("k", op.key).put("h", op.stamp).put("v", ArdiaJson.raw(op.value)))
            },
        )
        .toString().toByteArray()
}

/** A decoded sync file (`shared/contract/ardia/SPEC.md` §4). */
sealed interface ArdiaFile {
    data class Log(val device: String, val seq: Long, val at: Double, val ops: List<ArdiaOp>) : ArdiaFile

    data class Snapshot(
        val device: String,
        val at: Double,
        val covered: Map<String, Long>,
        val seen: Map<String, Double>,
        val records: Map<String, ArdiaRecord>,
    ) : ArdiaFile

    companion object {
        /** Null for a file this app can't read. */
        fun parse(payload: ByteArray): ArdiaFile? {
            val file = runCatching { JSONObject(String(payload)) }.getOrNull() ?: return null
            if (number(file.opt("v")) != 1.0) return null
            val device = file.opt("device") as? String ?: return null
            val at = number(file.opt("at")) ?: return null
            return when (file.opt("kind")) {
                "log" -> log(file, device, at)
                "snapshot" -> snapshot(file, device, at)
                else -> null
            }
        }

        private fun log(file: JSONObject, device: String, at: Double): Log? {
            val seq = count(file.opt("seq")) ?: return null
            val list = file.optJSONArray("ops") ?: return null
            val ops = mutableListOf<ArdiaOp>()
            for (index in 0 until list.length()) {
                val op = list.optJSONObject(index) ?: return null
                val key = op.opt("k") as? String ?: return null
                val stamp = op.opt("h") as? String ?: return null
                if (!op.has("v")) return null
                if (ArdiaScope.keeps(key)) ops += ArdiaOp(key, stamp, ArdiaScope.reduced(key, ArdiaJson.read(op.opt("v"))))
            }
            return Log(device, seq, at, ops)
        }

        private fun snapshot(file: JSONObject, device: String, at: Double): Snapshot? {
            val vv = file.optJSONObject("vv") ?: return null
            val seen = file.optJSONObject("seen") ?: return null
            val list = file.optJSONObject("records") ?: return null
            val records = mutableMapOf<String, ArdiaRecord>()
            for (key in list.keys()) {
                val record = list.optJSONObject(key) ?: return null
                val stamp = record.opt("h") as? String ?: return null
                val origin = record.optJSONArray("o")?.takeIf { it.length() == 2 } ?: return null
                val writer = origin.opt(0) as? String ?: return null
                val seq = count(origin.opt(1)) ?: return null
                if (!record.has("v")) return null
                if (ArdiaScope.keeps(key)) {
                    val value = ArdiaScope.reduced(key, ArdiaJson.read(record.opt("v")))
                    records[key] = ArdiaRecord(stamp, value, writer, seq)
                }
            }
            return Snapshot(
                device = device,
                at = at,
                covered = buildMap { for (id in vv.keys()) put(id, count(vv.opt(id)) ?: return null) },
                seen = buildMap { for (id in seen.keys()) put(id, number(seen.opt(id)) ?: return null) },
                records = records,
            )
        }

        private fun number(raw: Any?): Double? = (raw as? Number)?.toDouble()?.takeIf { it.isFinite() }

        private fun count(raw: Any?): Long? =
            number(raw)?.takeIf { it >= 0 && it < 9_007_199_254_740_992.0 && it == Math.floor(it) }?.toLong()

        /** Snapshots first, the ones that cover more last; then logs. */
        fun inOrder(files: List<Pair<String, ArdiaFile>>): List<Pair<String, ArdiaFile>> {
            val snapshots = files.filter { it.second is Snapshot }.sortedWith(
                compareBy(
                    { file -> (file.second as Snapshot).covered.values.sumOf { it.toDouble() } },
                    { (it.second as Snapshot).at },
                    { (it.second as Snapshot).device },
                    { it.first },
                ),
            )
            return snapshots + files.filter { it.second is Log }
        }
    }
}

/**
 * One scope of the sync (`app`, or `p:<profile>`), merged from its files the
 * way Ardia merges them, plus this device's changes that are not written yet.
 */
class ArdiaScope {
    val records = mutableMapOf<String, ArdiaRecord>()

    /** Per device, the change number up to which everything is merged. */
    val covered = mutableMapOf<String, Long>()

    /** Changes merged ahead of a gap. */
    val extra = mutableMapOf<String, Set<Long>>()

    /** Files already merged. */
    val files = mutableSetOf<String>()

    /** When each device last wrote here. */
    val seen = mutableMapOf<String, Double>()
    var seq = 0L
    var outbox = listOf<ArdiaOp>()
    var pending: ArdiaBatch? = null

    fun copy(): ArdiaScope = ArdiaScope().also {
        it.records += records
        it.covered += covered
        it.extra += extra
        it.files += files
        it.seen += seen
        it.seq = seq
        it.outbox = outbox
        it.pending = pending
    }

    override fun equals(other: Any?): Boolean = other is ArdiaScope && other.records == records &&
        other.covered == covered && other.extra == extra && other.files == files && other.seen == seen &&
        other.seq == seq && other.outbox == outbox && other.pending == pending

    override fun hashCode(): Int = records.size * 31 + seq.hashCode()

    fun value(key: String): ArdiaValue = records[key]?.value

    /** Live records under [prefix], keyed by what follows it. */
    fun live(prefix: String): Map<String, ArdiaValue> = buildMap {
        for ((key, record) in records) {
            if (record.value != null && key.startsWith(prefix)) put(key.substring(prefix.length), record.value)
        }
    }

    // MARK: Merging

    /**
     * Merges one file. False when part of it must wait, because a clock that
     * wrote it runs far ahead; the file is then read again later.
     */
    fun merge(file: ArdiaFile, clock: ClockBox, now: Double): Boolean = when (file) {
        is ArdiaFile.Log -> merge(file, clock, now)
        is ArdiaFile.Snapshot -> merge(file, clock, now)
    }

    class ClockBox(var clock: ArdiaClock)

    private fun merge(log: ArdiaFile.Log, clock: ClockBox, now: Double): Boolean {
        see(log.device, log.at)
        if (isMerged(log.device, log.seq)) return true
        var complete = true
        for (op in log.ops) {
            if (ArdiaClock.mustWait(op.stamp, now)) {
                complete = false
            } else {
                merge(ArdiaRecord(op.stamp, op.value, log.device, log.seq), op.key, clock, now)
            }
        }
        if (complete) markMerged(log.device, log.seq)
        return complete
    }

    private fun merge(snapshot: ArdiaFile.Snapshot, clock: ClockBox, now: Double): Boolean {
        for ((device, at) in snapshot.seen) see(device, at)
        see(snapshot.device, snapshot.at)
        val caps = mutableMapOf<String, Long>()
        for ((key, record) in snapshot.records) {
            if (isMerged(record.device, record.seq)) continue
            if (ArdiaClock.mustWait(record.stamp, now)) {
                caps[record.device] = minOf(caps[record.device] ?: Long.MAX_VALUE, record.seq - 1)
            } else {
                merge(record, key, clock, now)
            }
        }
        // A record the snapshot covers but no longer lists was cleaned away.
        val unsent = (pending?.ops.orEmpty() + outbox).associate { it.key to it.stamp }
        records.entries.removeAll { (key, record) ->
            key !in snapshot.records && unsent[key] != record.stamp &&
                (snapshot.covered[record.device] ?: 0) >= record.seq
        }
        for ((device, seq) in snapshot.covered) raiseMerged(device, minOf(seq, caps[device] ?: Long.MAX_VALUE))
        return caps.isEmpty()
    }

    private fun merge(record: ArdiaRecord, key: String, clock: ClockBox, now: Double) {
        clock.clock = clock.clock.observe(record.stamp, now)
        val current = records[key]
        if (current == null || record.supersedes(current)) records[key] = record
    }

    private fun see(device: String, time: Double) {
        if (time > (seen[device] ?: Double.NEGATIVE_INFINITY)) seen[device] = time
    }

    private fun isMerged(device: String, seq: Long): Boolean =
        (covered[device] ?: 0) >= seq || extra[device]?.contains(seq) == true

    private fun markMerged(device: String, seq: Long) {
        if ((covered[device] ?: 0) >= seq) return
        extra[device] = extra[device].orEmpty() + seq
        closeGap(device)
    }

    private fun raiseMerged(device: String, seq: Long) {
        if (seq <= (covered[device] ?: 0)) return
        covered[device] = seq
        closeGap(device)
    }

    private fun closeGap(device: String) {
        var top = covered[device] ?: 0
        val ahead = extra[device].orEmpty().filterTo(mutableSetOf()) { it > top }
        while (ahead.remove(top + 1)) top++
        covered[device] = top
        if (ahead.isEmpty()) extra.remove(device) else extra[device] = ahead
    }

    /** Drops the oldest history beyond what the list ever shows. */
    fun trimHistory() {
        val pages = records.filter { it.key.startsWith("h:") && it.value.value != null }
        if (pages.size <= MOST_HISTORY) return
        pages.entries.sortedBy { it.value.value.field("at").number ?: 0.0 }
            .take(pages.size - MOST_HISTORY)
            .forEach { records.remove(it.key) }
    }

    // MARK: Writing

    /** Settles the next change file of this device, or repeats the one whose write did not finish. */
    fun nextBatch(now: Double): ArdiaBatch? {
        pending?.let { return it }
        if (outbox.isEmpty()) return null
        seq++
        return ArdiaBatch(ArdiaKeys.newId(), seq, now, outbox).also {
            pending = it
            outbox = emptyList()
        }
    }

    fun finish(batch: ArdiaBatch, device: String) {
        if (pending?.seq != batch.seq) return
        pending = null
        files += batch.fileId
        markMerged(device, batch.seq)
        see(device, batch.at)
    }

    companion object {
        const val MOST_HISTORY = 3_000

        /** Passwords, extensions and settings stay out of this phone's copy. */
        fun keeps(key: String): Boolean = listOf("pws:", "ext:", "set:").none(key::startsWith)

        /** History can be tens of thousands of pages: only what the list shows of a page is kept. */
        fun reduced(key: String, value: ArdiaValue): ArdiaValue {
            val visits = value.field("vt").list
            if (!key.startsWith("h:") || visits == null) return value
            return mapOf("t" to (value.field("t").string ?: ""), "at" to (visits.mapNotNull { it.number }.maxOrNull() ?: 0.0))
        }
    }
}

/** This device's whole copy of an Ardia sync. */
class ArdiaReplica(val device: String = ArdiaKeys.newId()) {
    var clock = ArdiaClock()
    val scopes = mutableMapOf<String, ArdiaScope>()

    fun copy(): ArdiaReplica = ArdiaReplica(device).also { out ->
        out.clock = clock
        for ((name, scope) in scopes) out.scopes[name] = scope.copy()
    }

    override fun equals(other: Any?): Boolean = other is ArdiaReplica && other.device == device &&
        other.clock == clock && other.scopes == scopes

    override fun hashCode(): Int = device.hashCode()

    /** Changes one record here and queues it for the folder. */
    fun put(value: ArdiaValue, key: String, scope: String, now: Double) {
        val state = scopes.getOrPut(scope) { ArdiaScope() }
        val (next, stamp) = clock.tick(now, device)
        clock = next
        state.records[key] = ArdiaRecord(stamp, value, device, state.seq + 1)
        state.outbox = state.outbox.filter { it.key != key } + ArdiaOp(key, stamp, value)
    }

    /** Deletes a record; one that is not there needs no deletion. */
    fun remove(key: String, scope: String, now: Double) {
        if (scopes[scope]?.value(key) != null) put(null, key, scope, now)
    }

    /** Merges files read from a scope's folder. */
    fun merge(files: List<Pair<String, ArdiaFile>>, scope: String, now: Double) {
        if (files.isEmpty()) return
        val state = scopes.getOrPut(scope) { ArdiaScope() }
        val box = ArdiaScope.ClockBox(clock)
        for ((id, file) in ArdiaFile.inOrder(files)) if (state.merge(file, box, now)) state.files += id
        clock = box.clock
        state.trimHistory()
    }

    // MARK: Storage on this device

    fun encoded(): String {
        fun op(op: ArdiaOp) = JSONArray().put(op.key).put(op.stamp).put(ArdiaJson.raw(op.value))
        fun ops(list: List<ArdiaOp>) = JSONArray().also { out -> list.forEach { out.put(op(it)) } }
        val scopes = JSONObject()
        for ((name, scope) in this.scopes) {
            val out = JSONObject()
                .put(
                    "records",
                    JSONObject().also { all ->
                        for ((key, record) in scope.records) {
                            all.put(
                                key,
                                JSONArray().put(record.stamp).put(ArdiaJson.raw(record.value))
                                    .put(record.device).put(record.seq),
                            )
                        }
                    },
                )
                .put("covered", JSONObject().also { all -> scope.covered.forEach { (id, seq) -> all.put(id, seq) } })
                .put(
                    "extra",
                    JSONObject().also { all -> scope.extra.forEach { (id, list) -> all.put(id, JSONArray(list.sorted())) } },
                )
                .put("files", JSONArray(scope.files.sorted()))
                .put("seen", JSONObject().also { all -> scope.seen.forEach { (id, at) -> all.put(id, at) } })
                .put("seq", scope.seq)
                .put("outbox", ops(scope.outbox))
            scope.pending?.let {
                out.put(
                    "pending",
                    JSONObject().put("id", it.fileId).put("seq", it.seq).put("at", it.at).put("ops", ops(it.ops)),
                )
            }
            scopes.put(name, out)
        }
        return JSONObject()
            .put("version", VERSION)
            .put("device", device)
            .put("clock", JSONArray().put(clock.wall).put(clock.counter))
            .put("scopes", scopes)
            .toString()
    }

    companion object {
        const val APP = "app"
        private const val VERSION = 1

        fun scopeOfProfile(id: String): String = "p:$id"

        /** Null when [text] is not a copy this version wrote. */
        fun decode(text: String): ArdiaReplica? = runCatching {
            val file = JSONObject(text)
            require(file.getInt("version") == VERSION)
            val replica = ArdiaReplica(file.getString("device").also { require(it.isNotEmpty()) })
            val clock = file.getJSONArray("clock")
            replica.clock = ArdiaClock(clock.getDouble(0), clock.getDouble(1))
            fun ops(list: JSONArray) = List(list.length()) {
                val op = list.getJSONArray(it)
                ArdiaOp(op.getString(0), op.getString(1), ArdiaJson.read(op.opt(2)))
            }
            val scopes = file.getJSONObject("scopes")
            for (name in scopes.keys()) {
                val raw = scopes.getJSONObject(name)
                val scope = ArdiaScope()
                val records = raw.getJSONObject("records")
                for (key in records.keys()) {
                    val entry = records.getJSONArray(key)
                    scope.records[key] =
                        ArdiaRecord(entry.getString(0), ArdiaJson.read(entry.opt(1)), entry.getString(2), entry.getLong(3))
                }
                val covered = raw.getJSONObject("covered")
                for (id in covered.keys()) scope.covered[id] = covered.getLong(id)
                val extra = raw.getJSONObject("extra")
                for (id in extra.keys()) {
                    val list = extra.getJSONArray(id)
                    scope.extra[id] = List(list.length()) { list.getLong(it) }.toSet()
                }
                val files = raw.getJSONArray("files")
                for (index in 0 until files.length()) scope.files += files.getString(index)
                val seen = raw.getJSONObject("seen")
                for (id in seen.keys()) scope.seen[id] = seen.getDouble(id)
                scope.seq = raw.getLong("seq")
                scope.outbox = ops(raw.getJSONArray("outbox"))
                raw.optJSONObject("pending")?.let {
                    scope.pending =
                        ArdiaBatch(it.getString("id"), it.getLong("seq"), it.getDouble("at"), ops(it.getJSONArray("ops")))
                }
                replica.scopes[name] = scope
            }
            replica
        }.getOrNull()
    }
}
