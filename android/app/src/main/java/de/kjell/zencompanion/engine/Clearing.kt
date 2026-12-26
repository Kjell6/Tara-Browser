package de.kjell.zencompanion.engine

import org.json.JSONArray
import org.json.JSONObject

/**
 * One order to clear what websites left behind. It is written down until the
 * engine has carried it out: the app may be gone a moment after the tap, and
 * then the next start does it before any page loads.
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
) {
    /** One order for both, should the one before not be done yet. */
    fun after(earlier: Clearing?): Clearing = if (earlier == null) {
        this
    } else {
        Clearing(
            since = minOf(since, earlier.since),
            until = maxOf(until, earlier.until),
            newHosts = newHosts + earlier.newHosts,
            oldSites = (oldSites.keys + earlier.oldSites.keys).associateWith { host ->
                listOfNotNull(oldSites[host], earlier.oldSites[host]).min()
            },
        )
    }

    fun encode(): String = JSONObject()
        .put("since", since)
        .put("until", until)
        .put("newHosts", JSONArray(newHosts))
        .put("oldSites", JSONObject(oldSites))
        .toString()

    companion object {
        fun decode(text: String?): Clearing? = runCatching {
            val stored = JSONObject(text.orEmpty())
            val hosts = stored.getJSONArray("newHosts")
            val old = stored.getJSONObject("oldSites")
            Clearing(
                since = stored.getLong("since"),
                until = stored.getLong("until"),
                newHosts = List(hosts.length(), hosts::getString).toSet(),
                oldSites = old.keys().asSequence().associateWith(old::getLong),
            )
        }.getOrNull()
    }
}
