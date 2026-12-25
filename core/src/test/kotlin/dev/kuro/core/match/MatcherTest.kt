package dev.kuro.core.match

import dev.kuro.core.Screens
import dev.kuro.core.Tree
import dev.kuro.core.rules.Selector
import dev.kuro.core.rules.Selector.Leaf
import dev.kuro.core.rules.TextMatch
import dev.kuro.core.snapshot.UiNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MatcherTest {
    private val node = UiNode(
        id = 0,
        viewId = "app:id/skip",
        text = "Skip Ad",
        contentDescription = "Skip this ad",
        className = "android.widget.Button",
        clickable = true,
    )

    @Test
    fun `viewId matches exactly`() {
        assertTrue(Leaf(viewId = "app:id/skip").matches(node))
        assertFalse(Leaf(viewId = "skip").matches(node))
        assertFalse(Leaf(viewId = "app:id/skip_button").matches(node))
    }

    @Test
    fun `text equals, with and without case`() {
        assertTrue(Leaf(text = TextMatch.Equals("Skip Ad", false)).matches(node))
        assertFalse(Leaf(text = TextMatch.Equals("skip ad", false)).matches(node))
        assertTrue(Leaf(text = TextMatch.Equals("skip ad", true)).matches(node))
    }

    @Test
    fun `text contains and regex`() {
        assertTrue(Leaf(text = TextMatch.Contains("Ad", false)).matches(node))
        assertTrue(Leaf(text = TextMatch.Pattern(Regex("^Skip"))).matches(node))
        assertFalse(Leaf(text = TextMatch.Pattern(Regex("^Ad"))).matches(node))
    }

    @Test
    fun `content description, class name and clickable`() {
        assertTrue(Leaf(contentDescription = TextMatch.Contains("this ad", false)).matches(node))
        assertTrue(Leaf(className = "android.widget.Button").matches(node))
        assertFalse(Leaf(className = "Button").matches(node))
        assertTrue(Leaf(clickable = true).matches(node))
        assertFalse(Leaf(clickable = false).matches(node))
    }

    @Test
    fun `missing text never matches a text condition`() {
        val bare = UiNode(id = 1)
        assertFalse(Leaf(text = TextMatch.Contains("", false)).matches(bare))
        assertFalse(Leaf(contentDescription = TextMatch.Pattern(Regex(".*"))).matches(bare))
    }

    @Test
    fun `leaf fields all apply to the same node`() {
        assertTrue(Leaf(viewId = "app:id/skip", clickable = true).matches(node))
        assertFalse(Leaf(viewId = "app:id/skip", clickable = false).matches(node))
    }

    @Test
    fun `all and any`() {
        val yes = Leaf(viewId = "app:id/skip")
        val no = Leaf(viewId = "app:id/other")
        assertTrue(Selector.AllOf(listOf(yes, Leaf(clickable = true))).matches(node))
        assertFalse(Selector.AllOf(listOf(yes, no)).matches(node))
        assertTrue(Selector.AnyOf(listOf(no, yes)).matches(node))
        assertFalse(Selector.AnyOf(listOf(no, no)).matches(node))
    }

    @Test
    fun `findFirst searches the whole tree in document order`() {
        val root = Tree().run {
            node(children = arrayOf(
                node(children = arrayOf(node(viewId = "x", text = "first"))),
                node(viewId = "x", text = "second"),
            ))
        }
        assertEquals("first", Matcher.findFirst(Leaf(viewId = "x"), root)?.text)
        assertNull(Matcher.findFirst(Leaf(viewId = "y"), root))
    }

    @Test
    fun `tap target is the node itself when clickable`() {
        val root = Tree().run { node(children = arrayOf(node(viewId = "btn", clickable = true))) }
        assertEquals("btn", Matcher.findTapTarget(Leaf(viewId = "btn"), root)?.viewId)
    }

    @Test
    fun `tap target falls back to the nearest clickable ancestor`() {
        val root = Screens.adWithSkip() // root is clickable too; the nearer container must win
        val target = Matcher.findTapTarget(Leaf(viewId = "com.example.video:id/skip_label"), root)
        assertEquals(Screens.skipContainerId(root), target?.id)
    }

    @Test
    fun `no tap target when nothing in the chain is clickable`() {
        val root = Tree().run { node(children = arrayOf(node(children = arrayOf(node(viewId = "label"))))) }
        assertNull(Matcher.findTapTarget(Leaf(viewId = "label"), root))
    }

    @Test
    fun `tap target never comes from an unrelated branch`() {
        val root = Tree().run {
            node(children = arrayOf(
                node(viewId = "unrelated", clickable = true),
                node(children = arrayOf(node(viewId = "label"))),
            ))
        }
        assertNull(Matcher.findTapTarget(Leaf(viewId = "label"), root))
    }

    @Test
    fun `tap target skips matches with nothing tappable`() {
        val root = Tree().run {
            node(children = arrayOf(
                node(viewId = "label", text = "dead"),
                node(clickable = true, children = arrayOf(node(viewId = "label", text = "live"))),
            ))
        }
        val target = Matcher.findTapTarget(Leaf(viewId = "label"), root)
        assertEquals("live", target?.children?.single()?.text)
    }

    @Test
    fun `toString leaves out screen text`() {
        val s = node.toString()
        assertFalse("Skip Ad" in s)
        assertFalse("Skip this ad" in s)
    }
}
