package com.vincegosoftware.fsmeditor.core

import java.util.Base64

/**
 * The SVG and PNG exports: a model drawn as fsm-cli's `fsm export` draws its two files once written, by
 * fsm-editor-common ([Common]). The canvas draws the same with [Geometry], its port.
 */
object Images {
    /** A standalone SVG document, cropped to the diagram's content, in a light theme. */
    fun svg(model: FsmModel): String = render(model, "svg")

    /** A PNG image at twice the SVG's size (less when a side would exceed 16384 pixels), with the system's fonts. */
    fun png(model: FsmModel): ByteArray = Base64.getDecoder().decode(render(model, "png"))

    private fun render(model: FsmModel, format: String): String =
        ModelJson.str(Common.call("render", Common.args("model" to ModelJson.write(model), "format" to Common.str(format))) as? Map<*, *>, format)
}
