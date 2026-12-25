package dev.kuro.core

import dev.kuro.core.rules.ParseResult
import dev.kuro.core.rules.RuleParser
import dev.kuro.core.rules.RuleSet
import dev.kuro.core.snapshot.UiNode

fun resource(path: String): String =
    checkNotNull(object {}.javaClass.getResource("/$path")) { "missing test resource $path" }.readText()

fun parseOk(json: String): RuleSet = when (val result = RuleParser.parse(json, "android")) {
    is ParseResult.Ok -> result.rules
    is ParseResult.Invalid -> error("expected valid rules, got:\n${result.message}")
}

fun exampleRules(): RuleSet = parseOk(resource("rules/example-rules.json"))

/** Builds UI trees with unique ids. Use one instance per tree. */
class Tree {
    private var nextId = 0

    fun node(
        viewId: String? = null,
        text: String? = null,
        desc: String? = null,
        className: String? = null,
        clickable: Boolean = false,
        vararg children: UiNode,
    ) = UiNode(nextId++, viewId, text, desc, className, clickable, children.toList())
}

/** Screens of the fake app used in the example rules. */
object Screens {
    const val PKG = "com.example.video"
    private const val ID = "com.example.video:id/"

    fun video(): UiNode = Tree().run {
        node(className = "android.widget.FrameLayout", children = arrayOf(
            node(viewId = ID + "player", className = "android.view.SurfaceView"),
            node(viewId = ID + "title", text = "My holiday video", className = "android.widget.TextView"),
        ))
    }

    fun ad(): UiNode = Tree().run {
        node(className = "android.widget.FrameLayout", children = arrayOf(
            node(viewId = ID + "player", className = "android.view.SurfaceView"),
            node(viewId = ID + "ad_badge", text = "Ad", className = "android.widget.TextView"),
        ))
    }

    /** The skip label is not clickable itself; its parent container is. */
    fun adWithSkip(): UiNode = Tree().run {
        node(className = "android.widget.FrameLayout", clickable = true, children = arrayOf(
            node(viewId = ID + "player", className = "android.view.SurfaceView"),
            node(viewId = ID + "ad_badge", text = "Ad", className = "android.widget.TextView"),
            node(viewId = ID + "skip_container", className = "android.widget.LinearLayout", clickable = true, children = arrayOf(
                node(viewId = ID + "skip_label", text = "Skip", className = "android.widget.TextView"),
            )),
        ))
    }

    fun skipContainerId(root: UiNode): Int =
        flatten(root).single { it.viewId == ID + "skip_container" }.id

    fun flatten(root: UiNode): List<UiNode> = listOf(root) + root.children.flatMap { flatten(it) }
}
