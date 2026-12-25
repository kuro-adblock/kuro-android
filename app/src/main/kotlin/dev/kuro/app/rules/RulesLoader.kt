package dev.kuro.app.rules

import android.content.Context
import dev.kuro.core.rules.ParseResult
import dev.kuro.core.rules.RuleError
import dev.kuro.core.rules.RuleParser
import java.io.IOException

/** Loads the rules bundled in assets. Never throws: a missing or broken file comes back as [ParseResult.Invalid]. */
object RulesLoader {
    const val ASSET = "rules.json"

    fun load(context: Context): ParseResult {
        val text = try {
            context.assets.open(ASSET).bufferedReader().use { it.readText() }
        } catch (e: IOException) {
            return ParseResult.Invalid(listOf(RuleError("", "cannot read assets/$ASSET: ${e.message}")))
        }
        return RuleParser.parse(text, platform = "android")
    }
}
