package de.kjell.zencompanion

import de.kjell.zencompanion.sync.ZenSpaces
import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotCountsTests {
    private fun tab(id: String) = ZenSpaces.ZenTab(id = id, url = "https://$id.de", title = id)

    private fun space(id: String, pinned: List<ZenSpaces.ZenItem>, tabs: List<ZenSpaces.ZenItem>) =
        ZenSpaces.ZenSpace(id, id, icon = null, containerGuid = null, theme = null, pinned = pinned, tabs = tabs)

    @Test
    fun countsNestedTabsAndEssentialsApart() {
        val inner = ZenSpaces.ZenFolder("g", "Inner", icon = null, tabs = listOf(tab("b"), tab("c")))
        val folder = ZenSpaces.ZenFolder("f", "Docs", icon = null, tabs = listOf(tab("a")), subfolders = listOf(inner))
        val split = ZenSpaces.ZenSplit("p", gridType = null, tabs = listOf(tab("d"), tab("e")))
        val snapshot = ZenSpaces.ZenSnapshot(
            spaces = listOf(
                space("s1", listOf(ZenSpaces.ZenItem.Folder(folder), ZenSpaces.ZenItem.Split(split)), emptyList()),
                space("s2", emptyList(), listOf(ZenSpaces.ZenItem.Tab(tab("f")))),
            ),
            essentials = mapOf("default" to listOf(tab("g")), "work" to listOf(tab("h"))),
            fetchedAtMillis = 0L,
        )
        assertEquals(6, snapshot.tabCount)
        assertEquals(2, snapshot.essentialCount)
        assertEquals(0, ZenSpaces.ZenSnapshot(emptyList()).tabCount)
    }
}
