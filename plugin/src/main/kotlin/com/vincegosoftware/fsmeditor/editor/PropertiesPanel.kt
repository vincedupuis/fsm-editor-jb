package com.vincegosoftware.fsmeditor.editor

import com.intellij.openapi.application.ApplicationManager
import com.intellij.icons.AllIcons
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.popup.JBPopup
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.ui.ColorChooserService
import com.intellij.ui.InplaceButton
import com.intellij.ui.JBColor
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.util.ui.JBFont
import com.intellij.util.ui.JBUI
import com.intellij.util.ui.UIUtil
import com.vincegosoftware.fsmeditor.core.Check
import com.vincegosoftware.fsmeditor.core.Region
import com.vincegosoftware.fsmeditor.core.ConnectionPointInfo
import com.vincegosoftware.fsmeditor.core.DiagramSession
import com.vincegosoftware.fsmeditor.core.ElementColors
import com.vincegosoftware.fsmeditor.core.Expressions
import com.vincegosoftware.fsmeditor.core.Format
import com.vincegosoftware.fsmeditor.core.JsWhitespace
import com.vincegosoftware.fsmeditor.core.Labels
import com.vincegosoftware.fsmeditor.core.MachineKind
import com.vincegosoftware.fsmeditor.core.PointKind
import com.vincegosoftware.fsmeditor.core.RegionLayout
import com.vincegosoftware.fsmeditor.core.Tools
import com.vincegosoftware.fsmeditor.core.Transition
import com.vincegosoftware.fsmeditor.core.TransitionKind
import com.vincegosoftware.fsmeditor.core.Vertex
import com.vincegosoftware.fsmeditor.core.VertexType
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Container
import java.awt.Cursor
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GridLayout
import java.awt.KeyboardFocusManager
import java.awt.RenderingHints
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import javax.swing.BorderFactory
import javax.swing.BoxLayout
import javax.swing.Icon
import javax.swing.JButton
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingUtilities
import javax.swing.text.JTextComponent

/**
 * The properties of the selection (or of the machine when nothing is
 * selected). Text is checked against the grammar as it is committed:
 * invalid text is refused and stays in the field, marked, until fixed.
 */
class PropertiesPanel(private val editor: EditorPanel) : EditorPanel.WidthTrackingPanel() {
    private var rendering = false

    init {
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = JBUI.Borders.empty(8, 12, 24, 12)
    }

    private val s: DiagramSession? get() = editor.session
    private val th: Theme get() = Theme.current

    fun hasFocusInside(): Boolean {
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner ?: return false
        return SwingUtilities.isDescendingFrom(owner, this)
    }

    /** Applies the text field being edited in this panel, as losing the focus would. */
    fun applyFocusedField() {
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().focusOwner as? JComponent ?: return
        if (SwingUtilities.isDescendingFrom(owner, this)) (owner.getClientProperty(APPLY_KEY) as? Runnable)?.run()
    }

    fun focusFirstField() {
        findFirst(this)?.requestFocusInWindow()
    }

    private fun findFirst(root: Container): JComponent? {
        for (child in root.components) {
            if (child is JTextComponent && child.isEditable || child is ComboBox<*>) return child as JComponent
            if (child is Container) findFirst(child)?.let { return it }
        }
        return null
    }

    fun render() {
        // Clearing the panel commits a field that had the focus, which may ask for another render.
        if (rendering) return
        rendering = true
        try {
            build()
        } finally {
            rendering = false
        }
        revalidate()
        repaint()
    }

    private fun build() {
        removeAll()
        val s = s ?: return
        s.reindex()
        val ids = s.selection.toList()
        // In a diff or merge: what changed in the selected element.
        val diff = editor.diff
        val lines = if (diff != null && ids.size == 1) diff.details[ids[0]] else null
        if (diff != null && !lines.isNullOrEmpty()) {
            put(h4(if (diff.role == "result" || diff.role == "incoming" || diff.role == "current") "Differs between the two sides" else "Changes"))
            for (line in lines) put(EditorPanel.wrappingText(line))
        }
        if (ids.size > 1) {
            put(h3("${ids.size} elements selected"))
            put(muted("Drag to move them together. Ctrl+D duplicates, Ctrl+C and Ctrl+V copy between diagrams."))
            return
        }
        val v = if (ids.size == 1) s.index.vertex(ids[0]) else null
        if (v != null && !v.isTop) {
            vertexProps(s, v)
            return
        }
        val t = if (ids.size == 1) s.index.transition(ids[0]) else null
        if (t != null) {
            transitionProps(s, t)
            return
        }
        machineProps(s)
    }

    private fun put(vararg components: JComponent) {
        for (c in components) {
            c.alignmentX = Component.LEFT_ALIGNMENT
            super.add(c)
        }
    }

    private fun commit(props: Boolean = false) {
        s?.commit()
        if (props) editor.renderProps()
    }

    // ---------------------------------------------------------------- building blocks

    private fun h3(text: String) = EditorPanel.wrappingText(text).apply {
        font = JBFont.label().biggerOn(1f).asBold()
        border = JBUI.Borders.empty(4, 0, 10, 0)
    }

    private fun h4(text: String) = JBLabel(text.uppercase()).apply {
        font = JBFont.small()
        foreground = UIUtil.getContextHelpForeground()
        border = JBUI.Borders.empty(16, 0, 6, 0)
    }

    private fun muted(text: String) = EditorPanel.wrappingText(text, small = true).apply {
        border = JBUI.Borders.emptyBottom(8)
    }

    private fun button(text: String, onClick: () -> Unit, tooltip: String? = null): JComponent {
        val b = JButton(text)
        b.toolTipText = tooltip
        b.addActionListener { onClick() }
        return JPanel(FlowLayout(FlowLayout.LEFT, 0, JBUI.scale(2))).apply {
            isOpaque = false
            put(b)
            maximumSize = Dimension(Int.MAX_VALUE, preferredSize.height)
        }
    }

    private fun iconButton(tooltip: String, onClick: () -> Unit) =
        InplaceButton(tooltip, AllIcons.Actions.Close) { onClick() }.apply { border = JBUI.Borders.emptyLeft(4) }

    private fun smallButton(text: String, tooltip: String, onClick: () -> Unit) = JButton(text).apply {
        toolTipText = tooltip
        putClientProperty("ActionToolbar.smallVariant", true)
        addActionListener { onClick() }
    }

    private fun field(label: String?, control: JComponent, error: JComponent? = null): JComponent {
        val panel = JPanel()
        panel.layout = BoxLayout(panel, BoxLayout.Y_AXIS)
        panel.isOpaque = false
        panel.border = JBUI.Borders.emptyBottom(8)
        if (label != null) {
            panel.add(JBLabel(label).apply {
                font = JBFont.small()
                foreground = UIUtil.getContextHelpForeground()
                border = JBUI.Borders.emptyBottom(2)
                alignmentX = Component.LEFT_ALIGNMENT
            })
        }
        control.alignmentX = Component.LEFT_ALIGNMENT
        control.maximumSize = Dimension(Int.MAX_VALUE, control.preferredSize.height)
        panel.add(control)
        if (error != null) {
            error.alignmentX = Component.LEFT_ALIGNMENT
            panel.add(error)
        }
        return panel
    }

    private fun input(value: String, multiline: Boolean = false, rows: Int = 3, placeholder: String? = null): JTextComponent =
        if (multiline) {
            JBTextArea(value, rows, 20).apply {
                lineWrap = true
                wrapStyleWord = true
                font = JBFont.create(java.awt.Font(java.awt.Font.MONOSPACED, java.awt.Font.PLAIN, JBFont.label().size))
                border = BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(JBColor.border()), JBUI.Borders.empty(2, 4))
                if (placeholder != null) emptyText.text = placeholder
            }
        } else {
            JBTextField(value).apply { if (placeholder != null) emptyText.text = placeholder }
        }

    private fun errorLabel() = EditorPanel.wrappingText("", small = true).apply {
        foreground = th.error
        border = JBUI.Borders.emptyTop(2)
        isVisible = false
    }

    private fun markInvalid(tb: JTextComponent, invalid: Boolean) {
        tb.putClientProperty("JComponent.outline", if (invalid) "error" else null)
        tb.repaint()
    }

    /** Applies [apply] when [tb] loses the focus, or on Enter for a single-line field. */
    private fun onCommit(tb: JTextComponent, multiline: Boolean, apply: () -> Unit) {
        tb.putClientProperty(APPLY_KEY, Runnable { apply() })
        tb.addFocusListener(object : FocusAdapter() {
            override fun focusLost(e: FocusEvent) = apply()
        })
        if (!multiline) {
            tb.addKeyListener(object : KeyAdapter() {
                override fun keyPressed(e: KeyEvent) {
                    if (e.keyCode != KeyEvent.VK_ENTER) return
                    apply()
                    e.consume()
                }
            })
        }
    }

    /**
     * A text field applied when it loses focus or on Enter. With [check], text that breaks
     * the grammar is refused and kept in the field so it can be fixed.
     */
    private fun <T> textField(
        label: String, value: String, onChange: (T) -> Unit, check: (String) -> Check<T>, display: (T) -> String,
        placeholder: String? = null, multiline: Boolean = false, rows: Int = 3,
    ): JComponent {
        val tb = input(value, multiline, rows, placeholder)
        val error = errorLabel()
        var committed = tb.text
        onCommit(tb, multiline) {
            if (tb.text == committed) {
                // Back to the applied text after a refused one: no longer marked.
                markInvalid(tb, false)
                error.isVisible = false
                return@onCommit
            }
            val r = check(tb.text)
            if (!r.ok) {
                markInvalid(tb, true)
                error.text = r.error
                error.isVisible = true
                error.revalidate()
                return@onCommit
            }
            markInvalid(tb, false)
            error.isVisible = false
            committed = display(r.value)
            if (tb.text != committed) tb.text = committed
            onChange(r.value)
        }
        return field(label, tb, error)
    }

    private fun textField(
        label: String, value: String, onChange: (String) -> Unit, check: ((String) -> Check<String>)? = null,
        placeholder: String? = null, multiline: Boolean = false, rows: Int = 3,
    ): JComponent = textField(label, value, onChange, check ?: { Check.success(if (multiline) it.replace("\r\n", "\n") else it) }, { it }, placeholder, multiline, rows)

    private fun listField(label: String, value: List<String>, onChange: (List<String>) -> Unit, itemCheck: (String) -> Check<String>, placeholder: String) =
        textField(label, value.joinToString(", "), onChange, { Expressions.checkList(it, itemCheck) }, { it.joinToString(", ") }, placeholder)

    private class Option(val value: String, val label: String)

    private fun selectField(label: String, value: String, options: List<Pair<String, String>>, onChange: (String) -> Unit): JComponent {
        val items = options.map { Option(it.first, it.second) }
        val combo = ComboBox(items.toTypedArray())
        combo.renderer = object : SimpleListCellRenderer<Option>() {
            override fun customize(list: javax.swing.JList<out Option>, value: Option?, index: Int, selected: Boolean, hasFocus: Boolean) {
                text = value?.label ?: ""
            }
        }
        combo.selectedItem = items.firstOrNull { it.value == value }
        combo.addActionListener {
            val item = combo.selectedItem as? Option ?: return@addActionListener
            if (item.value != value) onChange(item.value)
        }
        return field(label, combo)
    }

    private fun issuesFor(vararg ids: String): JComponent? {
        val list = ids.flatMap { editor.issuesFor(it) }
        if (list.isEmpty()) return null
        val panel = JPanel()
        panel.layout = BoxLayout(panel, BoxLayout.Y_AXIS)
        panel.isOpaque = false
        panel.add(h4("Problems").apply { alignmentX = Component.LEFT_ALIGNMENT })
        for (i in list) {
            val row = JPanel(BorderLayout()).apply {
                isOpaque = false
                border = JBUI.Borders.empty(4, 0)
                alignmentX = Component.LEFT_ALIGNMENT
            }
            row.add(JBLabel(EditorPanel.severityGlyph(i.severity) + "  ").apply {
                foreground = EditorPanel.severityColor(th, i.severity)
                verticalAlignment = JBLabel.TOP
            }, BorderLayout.WEST)
            row.add(EditorPanel.wrappingText(i.message), BorderLayout.CENTER)
            panel.add(row)
        }
        return panel
    }

    // ---------------------------------------------------------------- colors

    /** A square of [color], or with a diagonal line for the default color. */
    private class SwatchIcon(private val color: Color?, private val size: Int, private val outline: Color, private val current: Boolean = false) : Icon {
        override fun getIconWidth() = size
        override fun getIconHeight() = size

        override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
            val g2 = g.create() as Graphics2D
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                val arc = JBUI.scale(4)
                if (color != null) {
                    g2.color = color
                    g2.fillRoundRect(x, y, size - 1, size - 1, arc, arc)
                } else {
                    g2.color = outline
                    g2.drawLine(x + 2, y + size - 3, x + size - 3, y + 2)
                }
                g2.color = outline
                g2.stroke = BasicStroke(if (current) JBUI.scale(2).toFloat() else 1f)
                g2.drawRoundRect(x, y, size - 1, size - 1, arc, arc)
            } finally {
                g2.dispose()
            }
        }
    }

    private fun swatch(color: Color?, size: Int, tooltip: String, current: Boolean = false, onClick: () -> Unit) =
        JButton(SwatchIcon(color, JBUI.scale(size), if (current) th.foreground else JBColor.border(), current)).apply {
            toolTipText = tooltip
            accessibleContext.accessibleName = tooltip
            isBorderPainted = false
            isContentAreaFilled = false
            isFocusPainted = true
            border = JBUI.Borders.empty(2)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            addActionListener { onClick() }
        }

    /** A swatch showing [value] (empty: the default color) that opens a palette; [onChange] gets a color or null. */
    private fun colorButton(value: String, onChange: (String?) -> Unit, title: String): JButton {
        val current = ElementColors.of(value)
        lateinit var button: JButton
        button = swatch(Theme.colorOf(current), 14, "$title: ${current ?: "default"}") { openPalette(button, current, title, onChange) }
        return button
    }

    private fun openPalette(anchor: JComponent, value: String?, title: String, onChange: (String?) -> Unit) {
        var popup: JBPopup? = null
        fun pick(c: String?) {
            popup?.cancel()
            if (c != value) onChange(c)
        }
        val grid = JPanel(GridLayout(2, 6, JBUI.scale(2), JBUI.scale(2))).apply { isOpaque = false }
        for (hex in ElementColors.PALETTE) grid.add(swatch(Theme.colorOf(hex), 20, hex, hex == value) { pick(hex) })
        val custom = JButton("Custom…").apply {
            toolTipText = "Choose any color"
            addActionListener {
                popup?.cancel()
                val chosen = ApplicationManager.getApplication().getService(ColorChooserService::class.java).showDialog(anchor, title, Theme.colorOf(value), false)
                    ?: return@addActionListener
                val hex = "#%02x%02x%02x".format(chosen.red, chosen.green, chosen.blue)
                if (hex != value) onChange(hex)
            }
        }
        val reset = JButton("Default").apply {
            toolTipText = "Remove the color"
            isEnabled = value != null
            addActionListener { pick(null) }
        }
        val buttons = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = JBUI.Borders.emptyTop(8)
            add(custom, BorderLayout.WEST)
            add(reset, BorderLayout.EAST)
        }
        val content = JPanel(BorderLayout()).apply {
            border = JBUI.Borders.empty(8)
            add(JBLabel(title).apply {
                font = JBFont.small()
                foreground = UIUtil.getContextHelpForeground()
                border = JBUI.Borders.emptyBottom(6)
            }, BorderLayout.NORTH)
            add(grid, BorderLayout.CENTER)
            add(buttons, BorderLayout.SOUTH)
        }
        popup = JBPopupFactory.getInstance().createComponentPopupBuilder(content, grid.getComponent(0) as JComponent)
            .setRequestFocus(true)
            .setFocusable(true)
            .setCancelOnClickOutside(true)
            .createPopup()
        popup.showUnderneathOf(anchor)
    }

    /** The "Color" row of an element. */
    /** The "Color" row of an element, or another color row named [name]. */
    private fun colorField(value: String, onChange: (String?) -> Unit, what: String, name: String = "Color"): JComponent {
        val row = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply {
            isOpaque = false
            border = JBUI.Borders.emptyBottom(8)
        }
        row.add(JBLabel(name).apply {
            font = JBFont.small()
            foreground = UIUtil.getContextHelpForeground()
            preferredSize = Dimension(maxOf(JBUI.scale(if (name == "Color") 40 else 104), preferredSize.width), preferredSize.height)
        })
        row.add(colorButton(value, onChange, "$name of $what"))
        row.add(JBLabel(ElementColors.of(value) ?: "Default").apply {
            font = JBFont.small()
            foreground = UIUtil.getContextHelpForeground()
            border = JBUI.Borders.emptyLeft(4)
        })
        row.maximumSize = Dimension(Int.MAX_VALUE, row.preferredSize.height)
        return row
    }

    /** Puts a color swatch at the right of a field's label (the field made by [field]). */
    private fun withColor(field: JComponent, value: String, onChange: (String?) -> Unit, what: String): JComponent {
        val label = field.getComponent(0) as? JBLabel ?: return field
        field.remove(0)
        val head = JPanel(BorderLayout()).apply {
            isOpaque = false
            border = label.border
            alignmentX = Component.LEFT_ALIGNMENT
        }
        label.border = null
        head.add(label, BorderLayout.CENTER)
        head.add(colorButton(value, onChange, "Color of $what").apply { border = JBUI.Borders.empty() }, BorderLayout.EAST)
        head.maximumSize = Dimension(Int.MAX_VALUE, head.preferredSize.height)
        field.add(head, 0)
        return field
    }

    private fun withColor(field: JComponent, s: DiagramSession, v: Vertex, key: String, what: String) =
        withColor(field, v.itemColors[key] ?: "", { s.setColor(v, key, it); editor.renderProps() }, what)

    private fun withColor(field: JComponent, s: DiagramSession, t: Transition, key: String?, what: String) =
        if (key == null) field else withColor(field, t.itemColors[key] ?: "", { s.setColor(t, key, it); editor.renderProps() }, what)

    private fun row(main: JComponent, vararg trailing: JComponent): JComponent {
        val row = JPanel(BorderLayout())
        row.isOpaque = false
        row.border = JBUI.Borders.emptyBottom(8)
        row.add(main, BorderLayout.CENTER)
        if (trailing.isNotEmpty()) {
            val east = JPanel(FlowLayout(FlowLayout.RIGHT, JBUI.scale(2), 0)).apply { isOpaque = false }
            trailing.forEach { east.add(it) }
            row.add(east, BorderLayout.EAST)
        }
        row.maximumSize = Dimension(Int.MAX_VALUE, row.preferredSize.height)
        return row
    }

    // ---------------------------------------------------------------- machine

    /** The properties of the state machine, shown when nothing or its top state is selected: its own, then its top state's. */
    private fun machineProps(s: DiagramSession) {
        val m = s.model
        val top = m.top
        put(
            h3("State Machine"),
            textField("Name", top.name, { top.name = it; commit() }, { s.nameCheck(top, it) }),
            // Chosen when the machine is created.
            field("Kind", muted(if (m.kind == MachineKind.Protocol) "Protocol state machine" else "Behavioral state machine")),
            textField("Context", m.context, { m.context = it; commit() }, Expressions::checkName, "e.g. DoorController"),
            textField("Documentation", m.documentation, { m.documentation = it; commit() }, multiline = true, rows = 4),
        )
        colorFields(s, top, "the state machine")
        stateProps(s, top)
        issuesFor("", top.id)?.let { put(it) }
        put(h4("Tips"))
        val tips = listOf(
            "Double-click" to "empty canvas to add a state; a name or label to edit it.",
            "Drag" to "the ⊕ handle of a selected element to draw a transition.",
            "Double-click" to "a transition to add a bend point, a bend point to remove it.",
            "Alt+click" to "(or middle-click) an element to edit its properties in a window; Alt+double-click a submachine state to open its machine.",
            "Drag" to "an end of a selected transition onto another element to reconnect it.",
            "Drag" to "a corner of a selected self-transition to reshape its loop; the far corner moves it to another corner of the state.",
            "Drop" to "an element entirely inside a region to nest it. It then stays in its region, which grows to hold it; right-click › Leave Parent takes it out.",
            "Drag" to "the line between two regions to resize the region before it.",
            "Drag" to "a composite state by its title bar or its border; dragging inside its regions selects what it encloses, a click there selects the state.",
            "Right-drag" to "Space+drag, middle-drag or two fingers pan; the wheel or a pinch zooms; F fits.",
            "Shift+click" to "a tool keeps it active.",
            "Label syntax" to if (m.kind == MachineKind.Protocol) "[isReady()] event / [isDone()]" else "event, after(2s) [isReady() && !isBusy()] / doIt(); log()",
            "Behaviors" to "are calls without arguments, e.g. start(); there are no variables.",
            "Time" to "after(500ms), after(2s), after(5m) or after(1h).",
        )
        for ((k, v) in tips) {
            put(EditorPanel.richText(Triple(k, true, null), Triple(" $v", false, UIUtil.getContextHelpForeground())).apply {
                border = JBUI.Borders.emptyBottom(4)
            })
        }
    }

    // ---------------------------------------------------------------- vertices

    private fun vertexProps(s: DiagramSession, v: Vertex) {
        val ix = s.index
        put(h3(v.type.title))
        val group = Tools.swappable.firstOrNull { v.type in it }
        if (group != null) {
            // Only the kinds the file can hold this pseudostate as, with its transitions and region.
            put(selectField("Kind", v.type.key, s.typeOptions(v).map { it.key to it.title }) { value ->
                VertexType.parseKey(value)?.let { s.changeType(v, it) }
                editor.renderProps()
            })
        }
        when (v.type) {
            VertexType.ConnectionPointRef -> refProps(s, v)
            VertexType.Comment -> {
                put(textField("Text", v.text, { v.text = it; commit() }, multiline = true, rows = 5))
                put(h4("Annotated elements"))
                val anchors = v.anchors.mapNotNull { a -> ix.vertex(a) ?: ix.transition(a) ?: s.allRegions().firstOrNull { it.id == a } }
                if (anchors.isEmpty()) put(muted("Drag the ⊕ handle onto an element to attach this comment."))
                for (a in anchors) {
                    val id = when (a) {
                        is Vertex -> a.id
                        is Transition -> a.id
                        else -> (a as Region).id
                    }
                    val text = when (a) {
                        is Transition -> "Transition ${Labels.transitionLabel(s.model, a)}"
                        is Region -> "Region ${Format.shown(a.name).ifEmpty { "(unnamed)" }}"
                        is Vertex -> if (a.isTop) "The state machine" else Format.shown(a.name).ifEmpty { a.type.title }
                        else -> ""
                    }
                    put(row(JBLabel(text), iconButton("Detach") {
                        v.anchors.remove(id)
                        commit(true)
                    }))
                }
            }
            // Initial and history pseudostates have no name in the file.
            else -> if (!DiagramSession.isStart(v)) {
                put(textField("Name", Format.shown(v.name), { v.name = it; commit() }, { s.nameCheck(v, it) }, if (Format.isGenerated(v.name)) "none shown (a generated name)" else null))
            }
        }
        colorFields(s, v, if (v.type == VertexType.Comment) "the comment" else Format.shown(v.name).ifEmpty { "the element" })

        if (v.type == VertexType.State) stateProps(s, v)

        issuesFor(v.id)?.let { put(it) }
    }

    /** The color of vertex [v], described as [what]. */
    private fun colorFields(s: DiagramSession, v: Vertex, what: String) {
        if (v.type == VertexType.State && v.regions.isNotEmpty()) {
            // A composite state has a color for its header and one for its regions.
            put(colorField(v.color, { s.setColor(v, null, it); editor.renderProps() }, what, "Title color"))
            put(colorField(v.itemColors["background"] ?: "", { s.setColor(v, "background", it); editor.renderProps() }, what, "Background color"))
        } else if (v.type != VertexType.Initial && v.type != VertexType.ShallowHistory && v.type != VertexType.DeepHistory) {
            // Initial and history pseudostates take their transition's color.
            put(colorField(v.color, { s.setColor(v, null, it); editor.renderProps() }, what))
        }
    }

    /** The properties of state [v]: its behaviors, submachine (none for the top state), regions and internal transitions. */
    private fun stateProps(s: DiagramSession, v: Vertex) {
        fun set(assign: (String) -> Unit): (String) -> Unit = {
            assign(it)
            commit()
        }
        put(
            textField("Stereotype", v.stereotype, set { v.stereotype = it }, Expressions::checkName, "e.g. Critical"),
            h4("Behaviors"),
        )
        // A protocol state machine's states have no entry, exit or do behaviors (shown when they do, to remove them).
        val behaviors = s.model.kind != MachineKind.Protocol
        if (behaviors || v.entry.isNotEmpty()) {
            put(withColor(textField("entry /", v.entry, set { v.entry = it }, Expressions::checkActions, "e.g. start(); log()"), s, v, "entry", "entry"))
        }
        if (behaviors || v.exit.isNotEmpty()) {
            put(withColor(textField("exit /", v.exit, set { v.exit = it }, Expressions::checkActions, "e.g. stop()"), s, v, "exit", "exit"))
        }
        if (behaviors || v.doActivity.isNotEmpty()) {
            put(withColor(textField("do /", v.doActivity, set { v.doActivity = it }, Expressions::checkActions, "e.g. poll()"), s, v, "doActivity", "do"))
        }
        put(
            withColor(
                listField("Deferrable events", v.deferrable, { v.deferrable = it.toMutableList(); commit() }, Expressions::checkEvent, "evA, evB"),
                s, v, "deferrable", "the deferrable events",
            ),
            withColor(
                textField("State invariant", v.invariant, set { v.invariant = it }, Expressions::checkCondition, "e.g. isRunning() && !isFaulty()"),
                s, v, "invariant", "the state invariant",
            ),
        )

        if (!v.isTop) submachineProps(s, v)

        if (v.submachine.isEmpty()) {
            put(h4(if (v.regions.size > 1) "Orthogonal regions" else "Regions"))
            for ((i, region) in v.regions.withIndex()) {
                val tb = input(Format.shown(region.name), placeholder = if (v.regions.size > 1) "Region ${i + 1}" else "no name")
                // A single region has no name shown: named only beside others.
                var committed = tb.text
                onCommit(tb, false) {
                    if (tb.text == committed) return@onCommit
                    val ok = s.nameCheck(region, tb.text)
                    if (!ok.ok) {
                        editor.toast(ok.error ?: "")
                        tb.text = committed
                        return@onCommit
                    }
                    region.name = ok.value
                    committed = tb.text
                    commit()
                }
                // The top state keeps a region: it is always composite.
                if (v.isTop && v.regions.size == 1) put(row(tb))
                else put(row(tb, iconButton("Remove region and its contents") {
                    s.removeRegion(v, region.id)
                    editor.renderProps()
                }))
            }
            put(button("+ Add region", {
                s.addRegion(v)
                editor.renderProps()
            }))
            if (v.regions.size > 1) {
                put(selectField(
                    "Region layout", if (v.regionLayout == RegionLayout.Horizontal) "horizontal" else "vertical",
                    listOf("vertical" to "Stacked (top to bottom)", "horizontal" to "Side by side"),
                ) {
                    s.setRegionLayout(v, if (it == "horizontal") RegionLayout.Horizontal else RegionLayout.Vertical)
                })
            }
        }

        put(h4("Internal transitions"))
        for (t in Labels.internalTransitions(s.model, v)) {
            val tb = input(Labels.transitionLabel(s.model, t))
            var committed = tb.text
            onCommit(tb, false) {
                if (tb.text == committed) {
                    // Back to the applied label after a refused one: no longer marked.
                    markInvalid(tb, false)
                    tb.toolTipText = null
                    return@onCommit
                }
                val err = Labels.applyLabel(s.model, t.copy(), tb.text, v)
                markInvalid(tb, err != null)
                tb.toolTipText = err
                if (err != null) {
                    editor.toast(err)
                    return@onCommit
                }
                s.applyLabel(t, tb.text)
                committed = Labels.transitionLabel(s.model, t)
                tb.text = committed
            }
            val colorOfInternal = colorButton(t.color, { s.setColor(t, null, it); editor.renderProps() }, "Color of ${Labels.transitionLabel(s.model, t).ifEmpty { "the internal transition" }}")
            put(row(tb, colorOfInternal, iconButton("Remove") {
                s.removeTransition(t)
                editor.renderProps()
            }))
        }
        put(button("+ Add internal transition", {
            s.addInternalTransition(v)
            editor.renderProps()
        }))
    }

    /** The submachine of state [v], and its connection point references. */
    private fun submachineProps(s: DiagramSession, v: Vertex) {
        put(h4("Submachine"))
        val current = v.submachine
        // Only what the file can hold: a state with regions or its own entry and exit points isn't offered a submachine,
        // and a submachine state with connection point references isn't offered none.
        val canBeSub = s.canBeSubmachine(v)
        val canBePlain = s.canBePlain(v)
        val options = mutableListOf<Pair<String, String>>()
        if (current.isEmpty() || canBePlain) options.add("" to "(none: not a submachine state)")
        if (current.isNotEmpty() || canBeSub) options.addAll(s.machines.map { it.href to "${it.name} (${it.file})" })
        if (current.isNotEmpty() && s.machines.none { it.href == current }) options.add(current to "${s.machineLabel(current)} (not found)")
        put(selectField("Referenced state machine", current, options) {
            s.setSubmachine(v, it)
            editor.renderProps()
        })
        if (s.machines.isEmpty() && current.isEmpty()) put(muted("No other state machine (.fsm) was found in the project."))
        if (current.isEmpty() && !canBeSub && s.machines.isNotEmpty()) put(muted("Remove its regions and its entry and exit points to make it a submachine state."))
        if (current.isNotEmpty() && !canBePlain) put(muted("Remove its connection point references to make it a plain state."))
        if (v.submachine.isNotEmpty()) {
            val href = v.submachine
            put(button("Open ${s.machineLabel(href)}", { editor.openSubmachine(href) }))
            submachineRefsSection(s, v)
        }
    }

    private fun kindText(k: PointKind) = if (k == PointKind.Exit) "exit" else "entry"

    private fun refProps(s: DiagramSession, v: Vertex) {
        val st = s.index.vertex(v.parent)
        val href = st?.submachine ?: ""
        val info = s.submachines[href]
        val machine = if (href.isNotEmpty()) s.machineLabel(href) else ""
        put(muted(if (st != null) "On ${Format.shown(st.name).ifEmpty { "a state" }}; refers to a point of ${machine.ifEmpty { "(no submachine set)" }}." else "Not attached to a state."))
        val pts: List<ConnectionPointInfo> = if (st != null) s.submachinePoints(st) else emptyList()
        if (pts.isNotEmpty()) {
            val cur = "${kindText(v.pointKind)}:${v.ref}"
            val options = pts.map { "${kindText(it.kind)}:${it.id}" to "${Format.shown(it.name).ifEmpty { "(unnamed)" }} (${kindText(it.kind)} point)" }.toMutableList()
            if (pts.none { "${kindText(it.kind)}:${it.id}" == cur }) options.add(0, cur to if (v.ref.isNotEmpty()) "${v.ref} (missing)" else "— choose a point —")
            put(selectField("Referenced point", cur, options) { value ->
                val i = value.indexOf(':')
                v.pointKind = if (value.substring(0, i) == "exit") PointKind.Exit else PointKind.Entry
                v.ref = value.substring(i + 1)
                commit(true)
            })
        } else {
            val why = when {
                href.isEmpty() -> ""
                info == null -> "Looking up the submachine…"
                !info.found -> "$machine was not found, so its points cannot be listed."
                else -> "$machine has no entry or exit points."
            }
            if (why.isNotEmpty()) put(muted(why))
            put(
                textField("Referenced point name", v.ref, { v.ref = JsWhitespace.trim(it); commit() }),
                selectField("Direction", kindText(v.pointKind), listOf("entry" to "Entry point", "exit" to "Exit point")) {
                    v.pointKind = if (it == "exit") PointKind.Exit else PointKind.Entry
                    commit(true)
                },
            )
        }
        if (href.isNotEmpty()) put(button("Open $machine", { editor.openSubmachine(href) }))
    }

    private fun submachineRefsSection(s: DiagramSession, v: Vertex) {
        put(h4("Connection point references"))
        val info = s.submachines[v.submachine]
        if (info == null) {
            put(muted("Looking up the submachine…"))
            return
        }
        if (!info.found) {
            put(muted("${s.machineLabel(v.submachine)} was not found. Pick another state machine above."))
            return
        }
        put(muted("From ${info.file}"))
        if (info.points.isEmpty()) {
            put(muted("${s.machineLabel(v.submachine)} has no entry or exit points. Add them in that machine, on the border of its top state."))
            return
        }
        val refs = s.refsOf(v)
        for (q in info.points) {
            val existing = refs.firstOrNull { it.ref == q.id }
            val label = EditorPanel.richText(
                Triple("${if (q.kind == PointKind.Entry) "○" else "⊗"} ${Format.shown(q.name).ifEmpty { "(unnamed)" }}", false, null),
                Triple(" · ${kindText(q.kind)}", false, UIUtil.getContextHelpForeground()),
            )
            val action = if (existing != null) {
                smallButton("Select", "Select the reference") { editor.reveal(existing.id) }
            } else {
                smallButton("Add", "Add a reference on the border") {
                    s.addAllReferences(v, q)
                    editor.renderProps()
                }
            }
            put(row(label, action))
        }
        if (s.freePoints(v).size > 1) {
            put(button("Add all references", {
                s.addAllReferences(v)
                editor.renderProps()
            }))
        }
    }

    // ---------------------------------------------------------------- transitions

    private fun transitionProps(s: DiagramSession, t: Transition) {
        val src = s.index.vertex(t.source)
        val tgt = s.index.vertex(t.target)
        fun nm(x: Vertex?) = if (x == null) "?" else Format.shown(x.name).ifEmpty { x.type.title }
        // Leaving an initial or history pseudostate: the file holds its target and action only.
        val start = DiagramSession.isStart(src)
        put(h3("Transition"), muted("${nm(src)} → ${nm(tgt)}"))
        // Only the kinds the transition can be, and triggers only where it can have them (or has them, to remove them).
        val kinds = s.kindOptions(t)
        if (!start && kinds.size > 1) {
            put(
                selectField("Kind", t.kind.key, kinds.map { it.key to it.name }) {
                    s.setKind(t, if (it == "internal") TransitionKind.Internal else if (it == "local") TransitionKind.Local else TransitionKind.External)
                    editor.renderProps()
                },
            )
        }
        put(colorField(t.color, { s.setColor(t, null, it); editor.renderProps() }, "the transition"))
        // Internal transitions drawn in their state's compartment take a single color.
        val inCompartment = t.kind == TransitionKind.Internal && t.source == t.target && src?.type == VertexType.State
        fun item(key: String) = if (inCompartment) null else key
        if (!start && (DiagramSession.takesTriggers(src, tgt) || t.triggers.isNotEmpty())) {
            put(
                withColor(
                    listField("Triggers", t.triggers, { t.triggers = it.toMutableList(); commit() }, Expressions::checkTrigger, "event, after(500ms), after(2s)"),
                    s, t, item("triggers"), "the triggers",
                ),
            )
        }
        if (s.model.kind == MachineKind.Protocol) {
            // A protocol transition's precondition is its guard: `else` on a choice's or junction's branch.
            val branch = Labels.allowsElse(src)
            if (DiagramSession.takesGuard(src, tgt) || t.precondition.isNotEmpty()) {
                put(
                    withColor(
                        textField(
                            "Precondition", t.precondition, { t.precondition = it; commit() },
                            { text ->
                                if (branch && text.trim() == "else" && DiagramSession.elseTaken(s.model, src, t)) Check.fail(DiagramSession.elseTakenMessage(src!!))
                                else if (branch) Expressions.checkGuard(text, true) else Expressions.checkCondition(text)
                            },
                            if (branch) "e.g. isOpen(), or else" else "e.g. isOpen()",
                        ),
                        s, t, item("precondition"), "the precondition",
                    ),
                )
            }
            if (!start) {
                put(
                    withColor(
                        textField("Postcondition", t.postcondition, { t.postcondition = it; commit() }, Expressions::checkCondition, "e.g. isClosed()"),
                        s, t, item("postcondition"), "the postcondition",
                    ),
                )
            }
            // A protocol transition has no guard or action: shown when it has one, to remove it.
            if (t.guard.isNotEmpty()) {
                put(withColor(textField("Guard", t.guard, { t.guard = it; commit() }, { Expressions.checkGuard(it, branch) }), s, t, item("guard"), "the guard"))
            }
            if (t.action.isNotEmpty()) {
                put(withColor(textField("Action", t.action, { t.action = it; commit() }, Expressions::checkActions), s, t, item("action"), "the action"))
            }
        } else {
            val allowElse = Labels.allowsElse(src)
            if (DiagramSession.takesGuard(src, tgt) || t.guard.isNotEmpty()) {
                put(
                    withColor(
                        textField(
                            "Guard", t.guard, { t.guard = it; commit() },
                            {
                                if (allowElse && it.trim() == "else" && DiagramSession.elseTaken(s.model, src, t)) Check.fail(DiagramSession.elseTakenMessage(src!!))
                                else Expressions.checkGuard(it, allowElse)
                            },
                            if (allowElse) "e.g. hasDisc() && !isJammed(), or else" else "e.g. hasDisc() && !isJammed()",
                        ),
                        s, t, item("guard"), "the guard",
                    ),
                )
            }
            put(withColor(textField("Action", t.action, { t.action = it; commit() }, Expressions::checkActions, "e.g. notify(); log()"), s, t, item("action"), "the action"))
            // Pre/postconditions only count in a protocol state machine: shown when the transition has them, to remove them.
            if (t.precondition.isNotEmpty()) {
                put(withColor(textField("Precondition", t.precondition, { t.precondition = it; commit() }, Expressions::checkCondition), s, t, item("precondition"), "the precondition"))
            }
            if (t.postcondition.isNotEmpty()) {
                put(withColor(textField("Postcondition", t.postcondition, { t.postcondition = it; commit() }, Expressions::checkCondition), s, t, item("postcondition"), "the postcondition"))
            }
        }
        put(h4("Routing"))
        val routing = JPanel(FlowLayout(FlowLayout.LEFT, 0, 0)).apply { isOpaque = false }
        routing.add(JButton("Straighten").apply {
            addActionListener {
                s.straighten(t)
                editor.renderProps()
            }
        })
        // Reversed, the target becomes the source: offered when it could be drawn that way.
        if (s.canReverse(t)) {
            routing.add(JButton("Reverse").apply {
                addActionListener {
                    s.reverse(t)
                    editor.renderProps()
                }
            })
        }
        routing.maximumSize = Dimension(Int.MAX_VALUE, routing.preferredSize.height)
        put(routing)
        issuesFor(t.id)?.let { put(it) }
    }

    private companion object {
        /** Client property of a text field holding what applies it. */
        const val APPLY_KEY = "fsm.apply"
    }
}
