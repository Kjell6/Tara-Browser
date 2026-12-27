package de.kjell.zencompanion.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * One order to clear what websites left behind. It is written down until the
 * engine says it has carried it out: the app may be gone a moment after the
 * tap, and then the next start does it before any page loads. Two orders stay
 * two, or the time between their periods would go as well.
 */
internal data class Clearing(
    /** 0 clears everything. */
    val since: Long,
    /** When the reader asked. What comes later stays, however late this runs. */
    val until: Long,
    /** Sites that were new in the period: their storage goes. */
    val newHosts: Set<String> = emptySet(),
    /** Older sites the history lets go of with this, by host with their first visit. */
    val oldSites: Map<String, Long> = emptyMap(),
    /** How often this was begun. */
    val tries: Int = 0,
) {
    private fun toJson(): JSONObject = JSONObject()
        .put("since", since)
        .put("until", until)
        .put("newHosts", JSONArray(newHosts))
        .put("oldSites", JSONObject(oldSites))
        .put("tries", tries)

    companion object {
        fun encode(orders: List<Clearing>): String = JSONArray(orders.map { it.toJson() }).toString()

        fun decode(text: String?): List<Clearing> = runCatching {
            val stored = JSONArray(text.orEmpty())
            List(stored.length()) { fromJson(stored.getJSONObject(it)) }
        }.getOrDefault(emptyList())

        private fun fromJson(stored: JSONObject): Clearing {
            val hosts = stored.getJSONArray("newHosts")
            val old = stored.getJSONObject("oldSites")
            return Clearing(
                since = stored.getLong("since"),
                until = stored.getLong("until"),
                newHosts = List(hosts.length(), hosts::getString).toSet(),
                oldSites = old.keys().asSequence().associateWith(old::getLong),
                tries = stored.getInt("tries"),
            )
        }
    }
}
