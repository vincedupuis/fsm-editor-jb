package com.vincegosoftware.fsmeditor.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * Geometry parity with fsm-cli, the reference: `src/test/geometry` is a copy of its `tests/drawings`
 * (machines and the SVG `fsm export` draws for them, text measured with
 * [Geometry.estimateLabelWidth]). After a geometry change there, copy the folder here and port the change until this
 * passes.
 */
class GeometryTest {
    private val dir = File(System.getProperty("fsm.geometry") ?: "src/test/geometry")

    @Test
    fun drawsTheGeometryFixturesAsTheReferenceSvgs() {
        val names = dir.listFiles { f -> f.name.endsWith(".fsm") }!!.map { it.name.removeSuffix(".fsm") }.sorted()
        assertTrue(names.size >= 20, "${names.size} fixtures in $dir")
        val failed = names.filter { name ->
            val session = DiagramSession(Load.loadModel(File(dir, "$name.fsm").readText(), File(dir, "$name.fsm.layout").readText()))
            SvgExport.export(session) != File(dir, "$name.svg").readText().replace("\r\n", "\n")
        }
        assertEquals(emptyList(), failed, "drawn differently from fsm-cli's SVG")
    }

    /** The SVG and PNG exports: fsm-cli's drawing of the model, through the sidecar. */
    @Test
    fun exportsDrawWhatFsmCliDraws() {
        for (name in listOf("MediaPlayer", "Order")) {
            val model = Load.loadModel(File(dir, "$name.fsm").readText(), File(dir, "$name.fsm.layout").readText())
            assertEquals(File(dir, "$name.svg").readText().replace("\r\n", "\n"), Images.svg(model))
            assertEquals("PNG", String(Images.png(model), 1, 3, Charsets.US_ASCII))
        }
        assertFailsWith<CommonException> { Images.svg(FsmModel().apply { transitions.add(Transition("t", "nowhere", "x")) }) }
    }
}
