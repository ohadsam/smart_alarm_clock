package com.smartring.app.migrate

import com.smartring.app.data.template.TemplateJson
import com.smartring.app.domain.model.Alarm
import com.smartring.app.domain.model.TemplateLibrary
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** What travels to a new phone: the alarms that ring on this phone, and the template library. */
data class MigrationData(val alarms: List<Alarm>, val library: TemplateLibrary)

/**
 * The "move to a new phone" file: one JSON document, reusing the template format so a field added
 * later is simply missing in an older file and takes its default. Pure of Android except org.json.
 *
 * Not carried, on purpose: the ring history and logs (they describe the old phone), alarms a parent
 * phone locked here or that this phone keeps for a child (they belong to the pairing, which must be
 * redone), and custom ringtone files (a content link means nothing on another phone, so they come
 * back as the default ringtone).
 */
object MigrationJson {
    const val APP = "smartring-migration"
    const val VERSION = 1
    const val MAX_ALARMS = 500
    const val MAX_BYTES = 2_000_000

    fun movable(a: Alarm) = !a.isLockedForUser && a.ringsOnThisDevice

    fun encode(alarms: List<Alarm>, library: TemplateLibrary): String = JSONObject().apply {
        put("app", APP); put("v", VERSION)
        put("alarms", JSONArray().apply {
            alarms.filter(::movable).take(MAX_ALARMS).forEach { a ->
                put(JSONObject().put("enabled", a.isEnabled).put("frozen", a.isFrozen).put("alarm", TemplateJson.encodeAlarm(a)))
            }
        })
        put("library", JSONObject(TemplateJson.encode(library)))
    }.toString()

    /** Null when [raw] is not a migration file (so the screen can say so kindly). */
    fun decode(raw: String?): MigrationData? {
        if (raw.isNullOrBlank() || raw.length > MAX_BYTES) return null
        val root = try { JSONObject(raw) } catch (e: JSONException) { return null }
        if (root.optString("app") != APP) return null
        val arr = root.optJSONArray("alarms") ?: JSONArray()
        val alarms = (0 until minOf(arr.length(), MAX_ALARMS)).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val a = o.optJSONObject("alarm") ?: return@mapNotNull null
            try {
                val dec = TemplateJson.decodeAlarm(a)
                dec.copy(
                    id = 0, isEnabled = o.optBoolean("enabled", true), isFrozen = o.optBoolean("frozen", false),
                    rings = dec.rings.map { it.copy(ringtoneUri = "default") },
                )
            } catch (e: JSONException) { null }
        }
        val lib = root.optJSONObject("library")?.let { TemplateJson.decode(it.toString()) } ?: TemplateLibrary()
        return MigrationData(alarms, lib)
    }

    private fun key(a: Alarm) = listOf(a.name, a.hour, a.minute, a.specificDateTime, a.repeatDaysBitmask, a.repeatFrequency)

    /** The incoming alarms that are not already on this phone, so receiving twice never doubles the list. */
    fun newOnes(existing: List<Alarm>, incoming: List<Alarm>): List<Alarm> {
        val seen = existing.map(::key).toMutableSet()
        return incoming.filter { seen.add(key(it)) }
    }
}
