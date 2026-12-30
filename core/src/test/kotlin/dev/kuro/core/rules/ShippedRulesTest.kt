package dev.kuro.core.rules

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/** The rules the app ships (rules/rules.json from the kuro-rules submodule) must be valid. */
class ShippedRulesTest {
    @Test
    fun `shipped rules parse`() {
        val file = File("../rules/rules.json") // Gradle runs tests from the module directory
        assumeTrue(file.exists(), "rules/rules.json does not exist yet")
        when (val result = RuleParser.parse(file.readText(), "android")) {
            is ParseResult.Ok -> assertTrue(result.rules.packages.isNotEmpty(), "no Android packages in the rules")
            is ParseResult.Invalid -> throw AssertionError("rules/rules.json is invalid:\n${result.message}")
        }
    }
}
