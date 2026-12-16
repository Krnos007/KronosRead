package com.kronosempire.kronosread.processing

internal data class RuleExchangePreview(
    val accepted: List<ContextualFilterRule>,
    val duplicates: List<String>,
    val invalid: List<String>,
)

internal object FilterRuleExchangeCodec {
    private const val FORMAT = "KronosReadFilterRules"
    private const val MAX_INPUT = 2_000_000
    private val headers = listOf("id", "name", "category", "pattern", "action", "replacement", "enabled", "ignoreCase", "scopeBookId")

    fun encodeJson(rules: List<ContextualFilterRule>): String = buildString {
        append("{\n  \"format\": \"").append(FORMAT).append("\",\n  \"version\": 1,\n  \"rules\": [")
        rules.forEachIndexed { index, rule ->
            if (index > 0) append(',')
            append("\n    {")
            val fields = listOf(
                "id" to rule.id, "name" to rule.name, "category" to rule.category,
                "pattern" to rule.pattern, "action" to rule.action.name,
                "replacement" to rule.replacement, "enabled" to rule.enabled.toString(),
                "ignoreCase" to rule.ignoreCase.toString(), "scopeBookId" to (rule.scopeBookId ?: "")
            )
            fields.forEachIndexed { fieldIndex, pair ->
                if (fieldIndex > 0) append(',')
                append("\n      \"").append(pair.first).append("\": ")
                if (pair.first == "enabled" || pair.first == "ignoreCase") append(pair.second)
                else append('"').append(escapeJson(pair.second)).append('"')
            }
            append("\n    }")
        }
        if (rules.isNotEmpty()) append('\n').append("  ")
        append("]\n}\n")
    }

    fun decodeJson(input: String, existing: List<ContextualFilterRule> = emptyList()): RuleExchangePreview {
        require(input.length <= MAX_INPUT) { "El archivo supera el límite de 2 MB." }
        val root = JsonReader(input).read() as? Map<*, *> ?: error("El JSON debe contener un objeto.")
        require(root["format"] == FORMAT) { "El archivo no pertenece al formato de reglas KronosRead." }
        require((root["version"] as? Number)?.toInt() == 1) { "Versión JSON no compatible." }
        val rows = root["rules"] as? List<*> ?: error("Falta la lista 'rules'.")
        return validate(rows.mapIndexed { i, row ->
            val obj = row as? Map<*, *> ?: error("La regla ${i + 1} no es un objeto.")
            ContextualFilterRule(
                id = obj["id"] as? String ?: "",
                name = obj["name"] as? String ?: "",
                category = obj["category"] as? String ?: "",
                pattern = obj["pattern"] as? String ?: "",
                action = runCatching { FilterAction.valueOf(obj["action"] as? String ?: "") }.getOrNull()
                    ?: error("La regla ${i + 1} tiene una acción inválida."),
                replacement = obj["replacement"] as? String ?: "",
                enabled = obj["enabled"] as? Boolean ?: true,
                ignoreCase = obj["ignoreCase"] as? Boolean ?: true,
                scopeBookId = (obj["scopeBookId"] as? String).orEmpty().ifBlank { null },
            )
        }, existing)
    }

    fun encodeCsv(rules: List<ContextualFilterRule>): String = buildString {
        append(headers.joinToString(",")).append("\r\n")
        rules.forEach { rule ->
            val values = listOf(rule.id, rule.name, rule.category, rule.pattern, rule.action.name,
                rule.replacement, rule.enabled.toString(), rule.ignoreCase.toString(), rule.scopeBookId.orEmpty())
            append(values.joinToString(",") { csvCell(it) }).append("\r\n")
        }
    }

    fun decodeCsv(input: String, existing: List<ContextualFilterRule> = emptyList()): RuleExchangePreview {
        require(input.length <= MAX_INPUT) { "El archivo supera el límite de 2 MB." }
        val rows = parseCsv(input)
        require(rows.isNotEmpty() && rows.first().map { it.trim() } == headers) {
            "La cabecera CSV no coincide con el formato KronosRead."
        }
        val invalid = mutableListOf<String>()
        val candidates = rows.drop(1).filterNot { it.all(String::isBlank) }.mapIndexedNotNull { index, row ->
            runCatching {
                require(row.size == headers.size) { "Número de columnas incorrecto." }
                ContextualFilterRule(
                    id = row[0], name = row[1], category = row[2], pattern = row[3],
                    action = FilterAction.valueOf(row[4]), replacement = row[5],
                    enabled = row[6].toBooleanStrict(), ignoreCase = row[7].toBooleanStrict(),
                    scopeBookId = row[8].ifBlank { null },
                )
            }.onFailure { invalid += "Fila ${index + 2}: ${it.message ?: "datos inválidos"}" }.getOrNull()
        }
        val result = validate(candidates, existing)
        return result.copy(invalid = invalid + result.invalid)
    }

    private fun validate(rules: List<ContextualFilterRule>, existing: List<ContextualFilterRule>): RuleExchangePreview {
        val accepted = mutableListOf<ContextualFilterRule>()
        val duplicates = mutableListOf<String>()
        val invalid = mutableListOf<String>()
        val fingerprints = existing.mapTo(mutableSetOf(), ::fingerprint)
        val ids = existing.mapTo(mutableSetOf()) { it.id }
        rules.forEachIndexed { index, rule ->
            val error = runCatching {
                require(rule.id.isNotBlank() && rule.id.length <= 100 && !rule.id.contains('.')) { "ID inválido." }
                require(rule.name.isNotBlank() && rule.name.length <= 200) { "Nombre vacío o demasiado largo." }
                require(rule.category.length <= 100) { "Categoría demasiado larga." }
                require(rule.pattern.isNotBlank() && rule.pattern.length <= 500) { "Patrón vacío o demasiado largo." }
                Regex(rule.pattern, if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
                require(rule.replacement.length <= 10_000) { "Sustitución demasiado larga." }
                require(rule.scopeBookId == null || rule.scopeBookId.length <= 100) { "Ámbito de libro inválido." }
            }.exceptionOrNull()
            if (error != null) {
                invalid += "Regla ${index + 1} (${rule.name.ifBlank { "sin nombre" }}): ${error.message}"
            } else if (rule.id in ids || !fingerprints.add(fingerprint(rule))) {
                duplicates += rule.name
            } else {
                ids += rule.id
                accepted += rule
            }
        }
        return RuleExchangePreview(accepted, duplicates, invalid)
    }

    private fun fingerprint(r: ContextualFilterRule) =
        listOf(r.pattern, r.action.name, r.replacement, r.ignoreCase.toString(), r.scopeBookId.orEmpty()).joinToString("\u0000")

    private fun escapeJson(value: String): String = buildString {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    private fun csvCell(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' })
            "\"" + value.replace("\"", "\"\"") + "\""
        else value

    private fun parseCsv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (quoted) {
                if (ch == '"' && i + 1 < input.length && input[i + 1] == '"') { cell.append('"'); i++ }
                else if (ch == '"') quoted = false else cell.append(ch)
            } else when (ch) {
                '"' -> { require(cell.isEmpty()) { "Comilla inesperada en CSV." }; quoted = true }
                ',' -> { row += cell.toString(); cell.setLength(0) }
                '\n' -> { row += cell.toString(); cell.setLength(0); rows += row; row = mutableListOf() }
                '\r' -> Unit
                else -> cell.append(ch)
            }
            i++
        }
        require(!quoted) { "Campo CSV entrecomillado sin cerrar." }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }

    private class JsonReader(private val source: String) {
        private var index = 0
        fun read(): Any? {
            val value = value()
            whitespace()
            require(index == source.length) { "Hay contenido adicional después del JSON." }
            return value
        }
        private fun value(): Any? {
            whitespace()
            require(index < source.length) { "JSON incompleto." }
            return when (source[index]) {
                '{' -> objectValue()
                '[' -> arrayValue()
                '"' -> stringValue()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> numberValue()
            }
        }
        private fun objectValue(): Map<String, Any?> {
            index++
            val result = linkedMapOf<String, Any?>()
            whitespace()
            if (take('}')) return result
            while (true) {
                whitespace()
                val key = stringValue()
                whitespace()
                require(take(':')) { "Falta ':' en objeto JSON." }
                require(!result.containsKey(key)) { "Clave JSON duplicada: $key" }
                result[key] = value()
                whitespace()
                if (take('}')) return result
                require(take(',')) { "Falta ',' en objeto JSON." }
            }
        }
        private fun arrayValue(): List<Any?> {
            index++
            val result = mutableListOf<Any?>()
            whitespace()
            if (take(']')) return result
            while (true) {
                result += value()
                whitespace()
                if (take(']')) return result
                require(take(',')) { "Falta ',' en array JSON." }
            }
        }
        private fun stringValue(): String {
            require(take('"')) { "Se esperaba una cadena JSON." }
            val out = StringBuilder()
            while (index < source.length) {
                val ch = source[index++]
                if (ch == '"') return out.toString()
                if (ch != '\\') { require(ch.code >= 0x20) { "Carácter de control en cadena JSON." }; out.append(ch); continue }
                require(index < source.length) { "Escape JSON incompleto." }
                when (val esc = source[index++]) {
                    '"', '\\', '/' -> out.append(esc)
                    'b' -> out.append('\b')
                    'f' -> out.append('\u000c')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    't' -> out.append('\t')
                    'u' -> {
                        require(index + 4 <= source.length) { "Escape Unicode incompleto." }
                        val code = source.substring(index, index + 4).toIntOrNull(16) ?: error("Escape Unicode inválido.")
                        out.append(code.toChar()); index += 4
                    }
                    else -> error("Escape JSON no válido.")
                }
            }
            error("Cadena JSON sin cerrar.")
        }
        private fun numberValue(): Number {
            val start = index
            while (index < source.length && source[index] in "-+0123456789.eE") index++
            require(index > start) { "Valor JSON no válido." }
            return source.substring(start, index).toDoubleOrNull() ?: error("Número JSON no válido.")
        }
        private fun <T> literal(word: String, result: T): T {
            require(source.startsWith(word, index)) { "Literal JSON no válido." }
            index += word.length
            return result
        }
        private fun whitespace() { while (index < source.length && source[index].isWhitespace()) index++ }
        private fun take(ch: Char): Boolean = if (index < source.length && source[index] == ch) { index++; true } else false
    }
}
