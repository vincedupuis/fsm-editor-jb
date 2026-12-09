package com.vincegosoftware.fsmeditor.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * docs/UML-CONFORMANCE.md and docs/conformance/ are a copy of fsm-cli's, of the version fsm-editor-common pins
 * (plugin/cli/docs, which scripts/fetch-common.sh copies): compared byte for byte. `FSM_UPDATE_DOCS=1 ./gradlew
 * :core:test` rewrites the copy.
 */
class DocsTest {
    private val root = File(System.getProperty("fsm.root") ?: "..")

    /** UML-CONFORMANCE.md and the files of conformance/ under [dir], relative to it. */
    private fun files(dir: File): List<String> {
        val doc = if (File(dir, "UML-CONFORMANCE.md").isFile) listOf("UML-CONFORMANCE.md") else emptyList()
        val conformance = File(dir, "conformance")
        val found = conformance.walkTopDown().filter { it.isFile }.map { it.relativeTo(dir).invariantSeparatorsPath }.sorted().toList()
        return doc + found
    }

    @Test
    fun umlConformanceIsFsmClis() {
        val source = File(root, "plugin/cli/docs")
        val copy = File(root, "docs")
        assertTrue(File(source, "UML-CONFORMANCE.md").isFile, "plugin/cli/docs: run scripts/fetch-common.sh")
        if (!System.getenv("FSM_UPDATE_DOCS").isNullOrEmpty()) {
            File(copy, "conformance").deleteRecursively()
            for (f in files(source)) File(source, f).copyTo(File(copy, f), overwrite = true)
        }
        val expected = files(source)
        assertEquals(expected, files(copy), "docs/ lists other files than fsm-cli has (FSM_UPDATE_DOCS=1 copies them)")
        val differ = expected.filterNot { File(source, it).readBytes().contentEquals(File(copy, it).readBytes()) }
        assertEquals(emptyList(), differ, "docs/ differs from fsm-cli (FSM_UPDATE_DOCS=1 copies it)")
    }
}
