package com.kronosempire.kronosread.processing

import android.content.SharedPreferences

internal class ContextualFilterRuleStore(
    private val preferences: SharedPreferences,
) {
    private val prefix = "contextualFilterRule."

    fun loadAll(): List<ContextualFilterRule> {
        val ids = preferences.all.keys
            .filter { it.startsWith(prefix) }
            .mapNotNull { key -> key.removePrefix(prefix).substringBefore('.', "").takeIf { it.isNotBlank() } }
            .distinct()
        return ids.mapNotNull(::load).sortedBy { it.name.lowercase() }
    }

    fun save(rule: ContextualFilterRule) {
        require(rule.id.isNotBlank() && !rule.id.contains('.')) { "Identificador de regla no válido." }
        preferences.edit()
            .putString(key(rule.id, "name"), rule.name)
            .putString(key(rule.id, "category"), rule.category)
            .putString(key(rule.id, "pattern"), rule.pattern)
            .putString(key(rule.id, "action"), rule.action.name)
            .putString(key(rule.id, "replacement"), rule.replacement)
            .putBoolean(key(rule.id, "enabled"), rule.enabled)
            .putBoolean(key(rule.id, "ignoreCase"), rule.ignoreCase)
            .putString(key(rule.id, "scopeBookId"), rule.scopeBookId.orEmpty())
            .apply()
    }

    fun setEnabled(id: String, enabled: Boolean) {
        if (load(id) != null) preferences.edit().putBoolean(key(id, "enabled"), enabled).apply()
    }

    fun delete(id: String) {
        preferences.edit().apply {
            listOf("name", "category", "pattern", "action", "replacement", "enabled", "ignoreCase", "scopeBookId")
                .forEach { remove(key(id, it)) }
        }.apply()
    }

    private fun load(id: String): ContextualFilterRule? {
        val name = preferences.getString(key(id, "name"), null) ?: return null
        val pattern = preferences.getString(key(id, "pattern"), null) ?: return null
        val action = runCatching {
            FilterAction.valueOf(preferences.getString(key(id, "action"), FilterAction.FOLD.name)!!)
        }.getOrNull() ?: return null
        return ContextualFilterRule(
            id = id,
            name = name,
            category = preferences.getString(key(id, "category"), "").orEmpty(),
            pattern = pattern,
            action = action,
            replacement = preferences.getString(key(id, "replacement"), "").orEmpty(),
            enabled = preferences.getBoolean(key(id, "enabled"), true),
            ignoreCase = preferences.getBoolean(key(id, "ignoreCase"), true),
            scopeBookId = preferences.getString(key(id, "scopeBookId"), "").orEmpty().ifBlank { null },
        )
    }

    private fun key(id: String, field: String) = prefix + id + "." + field
}
