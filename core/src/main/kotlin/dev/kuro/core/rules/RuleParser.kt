package dev.kuro.core.rules

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

/** One problem in a rules file. [path] points at the offending value, e.g. `apps[0].platforms.android.packages`. */
data class RuleError(val path: String, val message: String) {
    override fun toString() = "${path.ifEmpty { "(root)" }}: $message"
}

sealed interface ParseResult {
    data class Ok(val rules: RuleSet) : ParseResult

    data class Invalid(val errors: List<RuleError>) : ParseResult {
        val message: String get() = errors.joinToString("\n")
    }
}

/**
 * Parses and validates a rules file. Never throws on bad input: every problem it finds
 * is returned in [ParseResult.Invalid], so one run shows all mistakes at once.
 * The format is documented in docs/rule-format.md.
 */
object RuleParser {
    const val SUPPORTED_SCHEMA_VERSION = 1

    /** Platform keys allowed under `platforms`. Only the one being parsed is read. */
    val PLATFORMS: Set<String> = setOf("android", "windows", "linux", "macos", "browser")

    fun parse(json: String, platform: String): ParseResult {
        require(platform in PLATFORMS) { "unknown platform: $platform" }
        val root = try {
            Json.parseToJsonElement(json)
        } catch (e: IllegalArgumentException) { // kotlinx.serialization's SerializationException extends this
            val reason = e.message?.lineSequence()?.firstOrNull() ?: "parse error"
            return ParseResult.Invalid(listOf(RuleError("", "not valid JSON: $reason")))
        }
        val reader = Reader(platform)
        val rules = reader.ruleSet(root)
        return if (rules != null && reader.errors.isEmpty()) ParseResult.Ok(rules)
        else ParseResult.Invalid(reader.errors.toList())
    }
}

private val TEXT_OPERATORS = listOf("equals", "contains", "regex")
private val LEAF_KEYS = setOf("viewId", "text", "contentDescription", "className", "clickable")

private class Reader(private val platform: String) {
    val errors = mutableListOf<RuleError>()
    private val seenAppIds = mutableMapOf<String, String>()
    private val seenPackages = mutableMapOf<String, String>()

    fun ruleSet(root: JsonElement): RuleSet? {
        val o = obj(root, "") ?: return null
        keys(o, "", setOf("schemaVersion", "apps"))
        val version = int(o["schemaVersion"], "schemaVersion") ?: return null
        if (version != RuleParser.SUPPORTED_SCHEMA_VERSION) {
            // Stop here: the rest of a newer file may legitimately use keys this build doesn't know.
            return error(
                "schemaVersion",
                "version $version is not supported; this build of Kuro reads version ${RuleParser.SUPPORTED_SCHEMA_VERSION}",
            )
        }
        val apps = array(o["apps"], "apps") ?: return null
        if (apps.isEmpty()) return error("apps", "must list at least one app")
        val parsed = apps.mapIndexedNotNull { i, el -> app(el, "apps[$i]") }
        return RuleSet(version, parsed)
    }

    /** Returns null if the app has no rules for this platform, or if it has errors. */
    private fun app(el: JsonElement, path: String): AppRules? {
        val o = obj(el, path) ?: return null
        val before = errors.size
        keys(o, path, setOf("id", "name", "platforms"))

        val id = string(o["id"], at(path, "id"))
        if (id != null) {
            val previous = seenAppIds[id]
            if (previous != null) error(at(path, "id"), "duplicate app id \"$id\" (already used by $previous)")
            else seenAppIds[id] = path
        }
        val name = string(o["name"], at(path, "name"))

        val platformsPath = at(path, "platforms")
        val platforms = obj(o["platforms"], platformsPath) ?: return null
        if (platforms.isEmpty()) error(platformsPath, "must contain at least one platform")
        for (key in platforms.keys) {
            if (key !in RuleParser.PLATFORMS) {
                error(at(platformsPath, key), "unknown platform; expected one of: ${RuleParser.PLATFORMS.joinToString()}")
            }
        }

        val mine = platforms[platform] ?: return null
        val rules = platformRules(mine, at(platformsPath, platform))
        if (errors.size > before || id == null || name == null || rules == null) return null
        return AppRules(id, name, rules.packages, rules.adShowing, rules.skipAvailable)
    }

    private class PlatformRules(val packages: List<String>, val adShowing: Selector, val skipAvailable: Selector)

    private fun platformRules(el: JsonElement, path: String): PlatformRules? {
        val o = obj(el, path) ?: return null
        val before = errors.size
        keys(o, path, setOf("packages", "adShowing", "skipAvailable"))
        val packages = packages(o["packages"], at(path, "packages"))
        val adShowing = selector(o["adShowing"], at(path, "adShowing"))
        val skipAvailable = selector(o["skipAvailable"], at(path, "skipAvailable"))
        if (errors.size > before || packages == null || adShowing == null || skipAvailable == null) return null
        return PlatformRules(packages, adShowing, skipAvailable)
    }

    private fun packages(el: JsonElement?, path: String): List<String>? {
        val arr = array(el, path) ?: return null
        if (arr.isEmpty()) return error(path, "must list at least one package")
        val before = errors.size
        val result = arr.mapIndexedNotNull { i, item ->
            val itemPath = "$path[$i]"
            val name = string(item, itemPath) ?: return@mapIndexedNotNull null
            val previous = seenPackages[name]
            if (previous != null) error(itemPath, "package \"$name\" is already listed at $previous")
            else seenPackages[name] = itemPath
            name
        }
        return if (errors.size > before) null else result
    }

    private fun selector(el: JsonElement?, path: String): Selector? {
        val o = obj(el, path) ?: return null
        val combinators = listOf("all", "any").filter { it in o }
        if (combinators.isNotEmpty()) {
            if (o.size != 1) {
                return error(path, "\"all\" or \"any\" must be the only key in its object; found: ${o.keys.joinToString()}")
            }
            val key = combinators.single()
            val listPath = at(path, key)
            val arr = array(o[key], listPath) ?: return null
            if (arr.isEmpty()) return error(listPath, "must contain at least one selector")
            val parts = arr.mapIndexed { i, child -> selector(child, "$listPath[$i]") }
            if (parts.any { it == null }) return null
            val nonNull = parts.filterNotNull()
            return if (key == "all") Selector.AllOf(nonNull) else Selector.AnyOf(nonNull)
        }

        if (o.isEmpty()) {
            return error(path, "selector has no conditions; use one or more of: ${LEAF_KEYS.joinToString()}, all, any")
        }
        val before = errors.size
        keys(o, path, LEAF_KEYS)
        val leaf = Selector.Leaf(
            viewId = o["viewId"]?.let { string(it, at(path, "viewId")) },
            text = o["text"]?.let { textMatch(it, at(path, "text")) },
            contentDescription = o["contentDescription"]?.let { textMatch(it, at(path, "contentDescription")) },
            className = o["className"]?.let { string(it, at(path, "className")) },
            clickable = o["clickable"]?.let { bool(it, at(path, "clickable")) },
        )
        return if (errors.size > before) null else leaf
    }

    private fun textMatch(el: JsonElement, path: String): TextMatch? {
        val o = obj(el, path) ?: return null
        val before = errors.size
        keys(o, path, (TEXT_OPERATORS + "ignoreCase").toSet())
        val ops = TEXT_OPERATORS.filter { it in o }
        if (ops.size != 1) {
            return error(
                path,
                if (ops.isEmpty()) "needs one of: ${TEXT_OPERATORS.joinToString()}"
                else "use only one of ${TEXT_OPERATORS.joinToString()}; found: ${ops.joinToString()}",
            )
        }
        val ignoreCase = o["ignoreCase"]?.let { bool(it, at(path, "ignoreCase")) } ?: false
        val op = ops.single()
        val value = string(o[op], at(path, op)) ?: return null
        if (errors.size > before) return null
        return when (op) {
            "equals" -> TextMatch.Equals(value, ignoreCase)
            "contains" -> TextMatch.Contains(value, ignoreCase)
            else -> try {
                val options = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
                TextMatch.Pattern(Regex(value, options))
            } catch (e: IllegalArgumentException) { // PatternSyntaxException extends this
                val reason = (e as? java.util.regex.PatternSyntaxException)?.description ?: e.message
                error(at(path, op), "invalid regex \"$value\": $reason")
            }
        }
    }

    // --- small typed readers; each records an error and returns null on mismatch ---

    private fun obj(el: JsonElement?, path: String): JsonObject? = when (el) {
        null -> error(path, "is required")
        is JsonObject -> el
        else -> error(path, "must be an object, got ${describe(el)}")
    }

    private fun array(el: JsonElement?, path: String): JsonArray? = when (el) {
        null -> error(path, "is required")
        is JsonArray -> el
        else -> error(path, "must be an array, got ${describe(el)}")
    }

    private fun string(el: JsonElement?, path: String): String? = when {
        el == null -> error(path, "is required")
        el is JsonPrimitive && el !is JsonNull && el.isString ->
            if (el.content.isBlank()) error(path, "must not be empty") else el.content
        else -> error(path, "must be a string, got ${describe(el)}")
    }

    private fun bool(el: JsonElement, path: String): Boolean? {
        val value = (el as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.booleanOrNull
        return value ?: error(path, "must be true or false, got ${describe(el)}")
    }

    private fun int(el: JsonElement?, path: String): Int? {
        if (el == null) return error(path, "is required")
        val value = (el as? JsonPrimitive)?.takeIf { it !is JsonNull && !it.isString }?.intOrNull
        return value ?: error(path, "must be a whole number, got ${describe(el)}")
    }

    private fun keys(o: JsonObject, path: String, allowed: Set<String>) {
        for (key in o.keys) {
            if (key !in allowed) error(at(path, key), "unknown key; expected one of: ${allowed.joinToString()}")
        }
    }

    private fun describe(el: JsonElement): String = when (el) {
        is JsonNull -> "null"
        is JsonObject -> "an object"
        is JsonArray -> "an array"
        is JsonPrimitive -> when {
            el.isString -> "a string"
            el.booleanOrNull != null -> "a boolean"
            else -> "a number"
        }
    }

    private fun at(path: String, key: String) = if (path.isEmpty()) key else "$path.$key"

    /** Records an error. Returns null (typed as any nullable) so callers can `return error(...)`. */
    private fun error(path: String, message: String): Nothing? {
        errors += RuleError(path, message)
        return null
    }
}
