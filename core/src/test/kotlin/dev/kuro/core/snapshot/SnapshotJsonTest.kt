package dev.kuro.core.snapshot

import dev.kuro.core.Screens
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class SnapshotJsonTest {
    @Test
    fun `round trips a tree`() {
        val dump = SnapshotDump(Screens.PKG, Screens.adWithSkip())
        assertEquals(dump, SnapshotJson.decode(SnapshotJson.encode(dump)))
        assertEquals(dump, SnapshotJson.decode(SnapshotJson.encode(dump, pretty = true)))
    }

    @Test
    fun `leaves out empty fields`() {
        val json = SnapshotJson.encode(SnapshotDump("p", UiNode(id = 0)))
        assertEquals("""{"packageName":"p","root":{"id":0}}""", json)
        assertFalse("null" in json)
    }
}
