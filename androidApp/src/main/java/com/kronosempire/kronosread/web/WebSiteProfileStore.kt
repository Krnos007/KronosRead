package com.kronosempire.kronosread.web

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Persists user-owned site profiles locally; no profile data leaves the device. */
internal class WebSiteProfileStore(private val preferences: SharedPreferences) {
    fun all(): List<WebSiteProfile> = runCatching {
        val array = JSONArray(preferences.getString(KEY, "[]") ?: "[]")
        buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val removes = item.optJSONArray("removeSelectors") ?: JSONArray()
                add(
                    WebSiteProfile(
                        id = item.optString("id"),
                        displayName = item.optString("displayName"),
                        host = item.optString("host"),
                        contentSelector = item.optString("contentSelector", "article"),
                        selectorMode = item.optString("selectorMode", "CSS"),
                        titleSelector = item.optString("titleSelector", "h1"),
                        chapterLinkSelector = item.optString("chapterLinkSelector", "a[href]"),
                        removeSelectors = (0 until removes.length()).mapNotNull { removes.optString(it).takeIf(String::isNotBlank) },
                        nextChapterSelector = item.optString("nextChapterSelector", "a[rel=next]"),
                        requestDelayMillis = item.optLong("requestDelayMillis", 1200L)
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    fun save(profile: WebSiteProfile) {
        val errors = profile.validate()
        require(errors.isEmpty()) { errors.joinToString(" ") }
        val current = all().filterNot { it.id == profile.id || it.host.equals(profile.host, true) }
        val updated = current + profile
        val array = JSONArray()
        updated.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("displayName", item.displayName)
                put("host", item.host)
                put("contentSelector", item.contentSelector)
                put("selectorMode", item.selectorMode)
                put("titleSelector", item.titleSelector)
                put("chapterLinkSelector", item.chapterLinkSelector)
                put("removeSelectors", JSONArray(item.removeSelectors))
                put("nextChapterSelector", item.nextChapterSelector)
                put("requestDelayMillis", item.requestDelayMillis)
            })
        }
        preferences.edit().putString(KEY, array.toString()).apply()
    }

    fun findForUrl(url: String): WebSiteProfile? {
        val host = runCatching { URI(url.trim()).host }.getOrNull()
        return WebSiteProfileMatcher.bestMatch(host, all())
    }

    fun delete(id: String) {
        val array = JSONArray()
        all().filterNot { it.id == id }.forEach { item ->
            array.put(JSONObject().apply {
                put("id", item.id)
                put("displayName", item.displayName)
                put("host", item.host)
                put("contentSelector", item.contentSelector)
                put("selectorMode", item.selectorMode)
                put("titleSelector", item.titleSelector)
                put("chapterLinkSelector", item.chapterLinkSelector)
                put("removeSelectors", JSONArray(item.removeSelectors))
                put("nextChapterSelector", item.nextChapterSelector)
                put("requestDelayMillis", item.requestDelayMillis)
            })
        }
        preferences.edit().putString(KEY, array.toString()).apply()
    }

    companion object { private const val KEY = "webSiteProfilesV1" }
}
