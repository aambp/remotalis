package com.mremotedroid.app

import com.mremotedroid.app.data.db.NodeEntity
import com.mremotedroid.app.data.repo.TreeRow
import com.mremotedroid.app.ui.tree.Section
import org.junit.Assert.assertEquals
import org.junit.Test

class SectionTest {
    private fun row(id: String, parent: String?, folder: Boolean, depth: Int = 0) = TreeRow(
        NodeEntity(id, parent, if (folder) NodeEntity.TYPE_FOLDER else NodeEntity.TYPE_CONNECTION, id), depth, false
    )

    @Test
    fun connectionsGoUnderTheirFolder() {
        val rows = listOf(row("home", null, true), row("sub", "home", true, 1), row("a", "sub", false, 2), row("b", "home", false, 1), row("c", null, false))
        assertEquals(
            listOf("home" to listOf("b"), "sub" to listOf("a"), null to listOf("c")),
            Section.of(rows).map { s -> s.folder?.node?.id to s.machines.map { it.id } }
        )
    }

    @Test
    fun searchResultsWithoutTheirFolderAreKept() {
        assertEquals(listOf(null to listOf("a")), Section.of(listOf(row("a", "hidden", false))).map { s -> s.folder to s.machines.map { it.id } })
        assertEquals(emptyList<Section>(), Section.of(emptyList()))
    }
}
