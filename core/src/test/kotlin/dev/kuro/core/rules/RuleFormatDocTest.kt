package dev.kuro.core.rules

import dev.kuro.core.parseOk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

/** Keeps the rule-format doc (in the kuro-rules submodule) honest: its main example must be valid rules. */
class RuleFormatDocTest {
    @Test
    fun `the example in the rule format doc parses`() {
        val file = File("../rules/docs/rule-format.md") // Gradle runs tests from the module directory
        check(file.exists()) {
            "${file.path} is missing. Fetch the rules submodule: git submodule update --init"
        }
        val example = Regex("```json\\s*\\n(.*?)```", RegexOption.DOT_MATCHES_ALL).find(file.readText())!!.groupValues[1]
        val rules = parseOk(example)
        assertEquals(setOf("com.example.video"), rules.packages)
    }
}
