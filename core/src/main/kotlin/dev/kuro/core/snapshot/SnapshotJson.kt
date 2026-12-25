package dev.kuro.core.snapshot

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A UI tree together with the app it came from. Used for inspector dumps and test fixtures. */
@Serializable
data class SnapshotDump(
    val packageName: String,
    val root: UiNode,
)

/** Reads and writes [SnapshotDump] as JSON. */
object SnapshotJson {
    private val json = Json {
        explicitNulls = false // leave out null fields to keep dumps short
        encodeDefaults = false
    }

    private val prettyJson = Json(json) { prettyPrint = true }

    fun encode(dump: SnapshotDump, pretty: Boolean = false): String =
        (if (pretty) prettyJson else json).encodeToString(SnapshotDump.serializer(), dump)

    fun decode(text: String): SnapshotDump =
        json.decodeFromString(SnapshotDump.serializer(), text)
}
