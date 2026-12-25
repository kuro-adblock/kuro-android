package dev.kuro.core.rules

import dev.kuro.core.parseOk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** Keeps docs/rule-format.md honest: its main example must be valid rules. */
class RuleFormatDocTest {
    @Test
    fun `the example in docs-rule-format_md parses`() {
        val doc = File("../docs/rule-format.md").readText() // Gradle runs tests from the module directory
        val example = Regex("```json\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).find(doc)!!.groupValues[1]
        val rules = parseOk(example)
        assertEquals(setOf("com.example.video"), rules.packages)
    }
}
