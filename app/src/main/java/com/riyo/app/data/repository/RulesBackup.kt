package com.riyo.app.data.repository

import com.riyo.app.data.local.RuleEntity
import com.riyo.app.data.local.SpaceEntity
import org.json.JSONArray
import org.json.JSONObject

/**
 * Your setup as a local file you choose where to save: rules (apps, people, conversations, Spaces),
 * custom Spaces and mode adjustments. **No notification content** and no learning counts: only what
 * you told Riyo. Nothing leaves the phone unless you move the file yourself.
 */
data class SetupBackup(
    val rules: List<RuleEntity>,
    val spaces: List<SpaceEntity>,
    val modeSettings: Set<String>,
) {
    fun toJson(): String = JSONObject().apply {
        put("format", FORMAT)
        put("version", VERSION)
        put("rules", JSONArray().apply {
            rules.forEach { r ->
                put(JSONObject().apply {
                    put("scope", r.scope); put("action", r.action); putOpt("packageName", r.packageName); putOpt("sender", r.sender)
                    putOpt("category", r.category); put("label", r.label); put("createdAt", r.createdAt); putOpt("targetSpace", r.targetSpace)
                    put("origin", r.origin)
                })
            }
        })
        put("spaces", JSONArray().apply {
            spaces.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("icon", s.icon); put("accent", s.accent)
                    put("sortOrder", s.sortOrder); put("enabled", s.enabled); put("createdAt", s.createdAt); put("updatedAt", s.updatedAt)
                })
            }
        })
        put("modeSettings", JSONArray(modeSettings.sorted()))
    }.toString(2)

    companion object {
        const val FORMAT = "riyo-setup"
        const val VERSION = 1

        /** Null when the file isn't a Riyo setup file. */
        fun fromJson(json: String): SetupBackup? = runCatching {
            val o = JSONObject(json)
            if (o.optString("format") != FORMAT) return null
            fun JSONObject.str(k: String): String? = if (isNull(k) || !has(k)) null else getString(k)
            val rules = o.getJSONArray("rules").let { a ->
                (0 until a.length()).map { i ->
                    val r = a.getJSONObject(i)
                    RuleEntity(
                        scope = r.getString("scope"), action = r.getString("action"), packageName = r.str("packageName"), sender = r.str("sender"),
                        category = r.str("category"), label = r.getString("label"), createdAt = r.getLong("createdAt"),
                        targetSpace = r.str("targetSpace"), origin = r.optString("origin", "USER"),
                    )
                }
            }
            val spaces = o.optJSONArray("spaces")?.let { a ->
                (0 until a.length()).map { i ->
                    val s = a.getJSONObject(i)
                    SpaceEntity(s.getString("id"), s.getString("name"), s.getString("icon"), s.getString("accent"),
                        s.getInt("sortOrder"), s.getBoolean("enabled"), s.getLong("createdAt"), s.getLong("updatedAt"))
                }
            }.orEmpty()
            val mode = o.optJSONArray("modeSettings")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }.orEmpty()
            SetupBackup(rules, spaces, mode)
        }.getOrNull()
    }
}
