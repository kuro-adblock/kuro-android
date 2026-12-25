package dev.kuro.core.rules

import dev.kuro.core.exampleRules
import dev.kuro.core.parseOk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RuleParserTest {

    // --- valid input ---

    @Test
    fun `parses the example rules`() {
        val rules = exampleRules()
        assertEquals(1, rules.schemaVersion)
        assertEquals(setOf("com.example.video"), rules.packages)

        val app = checkNotNull(rules.forPackage("com.example.video"))
        assertEquals("example-video", app.id)
        val ad = app.adShowing as Selector.AnyOf
        assertEquals(Selector.Leaf(viewId = "com.example.video:id/ad_badge"), ad.parts[0])
        assertTrue(ad.parts[1] is Selector.AllOf)
        assertEquals(Selector.Leaf(viewId = "com.example.video:id/skip_label"), app.skipAvailable)
    }

    @Test
    fun `apps without rules for this platform are left out`() {
        val rules = exampleRules()
        assertEquals(listOf("example-video"), rules.apps.map { it.id })
        assertNull(rules.forPackage("com.desktop.only"))
    }

    @Test
    fun `leaf with several fields keeps all of them`() {
        val rules = parseOk(rulesWith(skip = """{ "viewId": "a:id/b", "clickable": true, "text": { "equals": "Skip", "ignoreCase": true } }"""))
        assertEquals(
            Selector.Leaf(viewId = "a:id/b", clickable = true, text = TextMatch.Equals("Skip", ignoreCase = true)),
            rules.apps.single().skipAvailable,
        )
    }

    // --- invalid input: every case must return Invalid with a useful path, never throw ---

    @Test
    fun `malformed JSON`() {
        val e = errors("{ \"schemaVersion\": 1, ")
        assertEquals("", e.single().path)
        assertTrue(e.single().message.startsWith("not valid JSON"))
    }

    @Test
    fun `root must be an object`() = assertError("[]", "", "must be an object, got an array")

    @Test
    fun `missing schemaVersion`() = assertError("""{ "apps": [] }""", "schemaVersion", "is required")

    @Test
    fun `unsupported schemaVersion`() =
        assertError("""{ "schemaVersion": 2, "apps": [] }""", "schemaVersion", "version 2 is not supported")

    @Test
    fun `schemaVersion as a string`() =
        assertError("""{ "schemaVersion": "1", "apps": [] }""", "schemaVersion", "must be a whole number, got a string")

    @Test
    fun `empty app list`() = assertError("""{ "schemaVersion": 1, "apps": [] }""", "apps", "at least one app")

    @Test
    fun `unknown top-level key`() =
        assertError(rulesWith().replace("\"apps\"", "\"extra\": 1, \"apps\""), "extra", "unknown key")

    @Test
    fun `unknown platform`() = assertError(
        """{ "schemaVersion": 1, "apps": [ { "id": "x", "name": "X", "platforms": { "andriod": {} } } ] }""",
        "apps[0].platforms.andriod", "unknown platform",
    )

    @Test
    fun `missing skip rule`() = assertError(
        rulesWith().replace(""", "skipAvailable": { "viewId": "a:id/skip" }""", ""),
        "apps[0].platforms.android.skipAvailable", "is required",
    )

    @Test
    fun `empty package list`() = assertError(
        rulesWith().replace("""["com.a"]""", "[]"),
        "apps[0].platforms.android.packages", "at least one package",
    )

    @Test
    fun `selector without conditions`() = assertError(
        rulesWith(ad = "{}"), "apps[0].platforms.android.adShowing", "selector has no conditions",
    )

    @Test
    fun `unknown selector key`() = assertError(
        rulesWith(ad = """{ "resourceId": "a:id/x" }"""), "apps[0].platforms.android.adShowing.resourceId", "unknown key",
    )

    @Test
    fun `empty any`() = assertError(
        rulesWith(ad = """{ "any": [] }"""), "apps[0].platforms.android.adShowing.any", "at least one selector",
    )

    @Test
    fun `all mixed with a leaf field`() = assertError(
        rulesWith(ad = """{ "all": [ { "viewId": "a:id/x" } ], "viewId": "a:id/y" }"""),
        "apps[0].platforms.android.adShowing", "must be the only key",
    )

    @Test
    fun `nested error has full path`() = assertError(
        rulesWith(ad = """{ "any": [ { "viewId": "a:id/x" }, { "all": [ { "clickable": "yes" } ] } ] }"""),
        "apps[0].platforms.android.adShowing.any[1].all[0].clickable", "must be true or false, got a string",
    )

    @Test
    fun `invalid regex`() = assertError(
        rulesWith(ad = """{ "text": { "regex": "(unclosed" } }"""),
        "apps[0].platforms.android.adShowing.text.regex", "invalid regex",
    )

    @Test
    fun `text match with two operators`() = assertError(
        rulesWith(ad = """{ "text": { "equals": "Ad", "contains": "A" } }"""),
        "apps[0].platforms.android.adShowing.text", "use only one of",
    )

    @Test
    fun `text match without operator`() = assertError(
        rulesWith(ad = """{ "text": { "ignoreCase": true } }"""),
        "apps[0].platforms.android.adShowing.text", "needs one of",
    )

    @Test
    fun `text given as a plain string`() = assertError(
        rulesWith(ad = """{ "text": "Ad" }"""),
        "apps[0].platforms.android.adShowing.text", "must be an object, got a string",
    )

    @Test
    fun `empty viewId`() = assertError(
        rulesWith(ad = """{ "viewId": "  " }"""), "apps[0].platforms.android.adShowing.viewId", "must not be empty",
    )

    @Test
    fun `package listed by two apps`() {
        val json = """
            { "schemaVersion": 1, "apps": [
              ${app("one", "com.same")},
              ${app("two", "com.same")}
            ] }
        """
        assertError(json, "apps[1].platforms.android.packages[0]", "already listed at apps[0].platforms.android.packages[0]")
    }

    @Test
    fun `duplicate app id`() {
        val json = """{ "schemaVersion": 1, "apps": [ ${app("same", "com.a")}, ${app("same", "com.b")} ] }"""
        assertError(json, "apps[1].id", "duplicate app id")
    }

    @Test
    fun `reports every error at once`() {
        val json = """{ "schemaVersion": 1, "apps": [ { "id": "", "name": 3, "platforms": { "android": {
            "packages": ["com.a"], "adShowing": {}, "skipAvailable": { "text": { "regex": "[" } } } } } ] }"""
        val paths = errors(json).map { it.path }.toSet()
        assertEquals(
            setOf(
                "apps[0].id",
                "apps[0].name",
                "apps[0].platforms.android.adShowing",
                "apps[0].platforms.android.skipAvailable.text.regex",
            ),
            paths,
        )
    }

    @Test
    fun `error messages are readable`() {
        val e = errors(rulesWith(ad = "{}")).single()
        assertTrue(e.toString().startsWith("apps[0].platforms.android.adShowing: selector has no conditions"))
    }

    // --- helpers ---

    private fun app(id: String, pkg: String) = """
        { "id": "$id", "name": "$id", "platforms": { "android": {
          "packages": ["$pkg"], "adShowing": { "viewId": "a:id/ad" }, "skipAvailable": { "viewId": "a:id/skip" } } } }
    """

    private fun rulesWith(
        ad: String = """{ "viewId": "a:id/ad" }""",
        skip: String = """{ "viewId": "a:id/skip" }""",
    ) = """{ "schemaVersion": 1, "apps": [ { "id": "a", "name": "A", "platforms": { "android": { "packages": ["com.a"], "adShowing": $ad, "skipAvailable": $skip } } } ] }"""

    private fun errors(json: String): List<RuleError> = when (val result = RuleParser.parse(json, "android")) {
        is ParseResult.Ok -> error("expected invalid rules, but they parsed")
        is ParseResult.Invalid -> result.errors
    }

    private fun assertError(json: String, path: String, messagePart: String) {
        val all = errors(json)
        val match = all.firstOrNull { it.path == path && messagePart in it.message }
        assertNotNull(match, "expected an error at '$path' containing '$messagePart', got:\n${all.joinToString("\n")}")
    }
}
