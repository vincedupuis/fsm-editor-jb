package com.vincegosoftware.fsmeditor.core

/*
 * In-memory UML state machine model. Files store it as JSON, the model and its
 * layout in two files (see Format; files of earlier versions are XMI, see Xmi);
 * the diagram editor works on this form, with absolute coordinates. Ids are
 * derived from the names when a file is read; the editor makes its own for the
 * elements it creates.
 *
 * The hierarchy is flat: every vertex points to its owner through
 * Vertex.parent, which is either the id of a region of a composite state or,
 * for connection points, the id of the owning state.
 *
 * One vertex has no parent (""): the machine's top state (FsmModel.top), a
 * composite state that holds everything else. Its name is the machine's, and
 * its entry and exit points are the machine's; a submachine state that
 * references this machine exposes them through ConnectionPointRef vertices
 * placed on its border.
 */

enum class VertexType {
    State,
    Final,
    Initial,
    ShallowHistory,
    DeepHistory,
    Choice,
    Junction,
    Fork,
    Join,
    EntryPoint,
    ExitPoint,
    Terminate,
    ConnectionPointRef,
    Comment;

    val isPseudostate: Boolean
        get() = this == Initial || this == ShallowHistory || this == DeepHistory || this == Choice ||
            this == Junction || this == Fork || this == Join || this == EntryPoint || this == ExitPoint || this == Terminate

    val isPointType: Boolean
        get() = this == EntryPoint || this == ExitPoint || this == ConnectionPointRef

    /** The name used in files and messages: `shallowHistory`, `connectionPointRef`… */
    val key: String
        get() = name[0].lowercaseChar() + name.substring(1)

    /** Lowercase label used in validation messages. */
    val label: String
        get() = when (this) {
            State -> "state"
            Final -> "final state"
            Initial -> "initial pseudostate"
            ShallowHistory -> "shallow history"
            DeepHistory -> "deep history"
            Choice -> "choice"
            Junction -> "junction"
            Fork -> "fork"
            Join -> "join"
            EntryPoint -> "entry point"
            ExitPoint -> "exit point"
            ConnectionPointRef -> "connection point reference"
            Terminate -> "terminate"
            Comment -> "comment"
        }

    /** Title-case label used in the editor. */
    val title: String
        get() = when (this) {
            State -> "State"
            Final -> "Final State"
            Initial -> "Initial"
            ShallowHistory -> "Shallow History"
            DeepHistory -> "Deep History"
            Choice -> "Choice"
            Junction -> "Junction"
            Fork -> "Fork"
            Join -> "Join"
            EntryPoint -> "Entry Point"
            ExitPoint -> "Exit Point"
            Terminate -> "Terminate"
            ConnectionPointRef -> "Connection Point Reference"
            Comment -> "Comment"
        }

    /** Default size (width, height) of a new or unplaced vertex. */
    val defaultSize: Pair<Double, Double>
        get() = when (this) {
            State -> 140.0 to 60.0
            Final -> 26.0 to 26.0
            Initial -> 20.0 to 20.0
            ShallowHistory, DeepHistory -> 26.0 to 26.0
            Choice -> 28.0 to 28.0
            Junction -> 14.0 to 14.0
            Fork, Join -> 90.0 to 8.0
            EntryPoint, ExitPoint, ConnectionPointRef -> 16.0 to 16.0
            Terminate -> 20.0 to 20.0
            Comment -> 160.0 to 64.0
        }

    companion object {
        fun parseKey(key: String?): VertexType? = entries.firstOrNull { it.key == key }
    }
}

enum class PointKind { Entry, Exit }

enum class TransitionKind {
    External, Internal, Local;

    val key: String get() = name.lowercase()
}

enum class MachineKind { Behavioral, Protocol }

enum class RegionLayout { Vertical, Horizontal }

data class PointD(val x: Double, val y: Double) {
    override fun toString() = "$x,$y"
}

/**
 * Diagram colors (`#rrggbb`): an element's own `color`, and per item in
 * `itemColors`, keyed by [ITEM_KEYS].
 */
object ElementColors {
    /**
     * Items of a state or transition that can have their own color, in file order:
     * `background` is the fill of a composite state's regions (its own color tints
     * only the header then), the others are items of the text.
     */
    val ITEM_KEYS = listOf(
        "background", "entry", "exit", "doActivity", "deferrable", "invariant",
        "triggers", "guard", "action", "precondition", "postcondition",
    )

    /** Colors offered by the properties panel, readable on light and dark backgrounds. */
    val PALETTE = listOf(
        "#e5484d", "#f76b15", "#d4a20b", "#30a46c", "#12a594", "#0090ff",
        "#3e63dd", "#8e4ec6", "#d6409f", "#a18072", "#8b8d98", "#5b5bd6",
    )

    /** Share of a shape's color in the tint of its fill. */
    const val TINT_AMOUNT = 0.16

    fun isColor(s: String?): Boolean =
        s != null && s.length == 7 && s[0] == '#' && s.substring(1).all { it in '0'..'9' || it in 'a'..'f' }

    /** The element's own color, or null. */
    fun of(own: String?): String? = if (isColor(own)) own else null

    /** The background color of a composite state's regions, or null (it doesn't fall back to the state's own color). */
    fun background(items: Map<String, String>): String? = of(items["background"])

    /** The color of one item: its own, else the element's, else null. */
    fun item(own: String, items: Map<String, String>, key: String): String? = of(items[key]) ?: of(own)

    /** Red, green and blue of a `#rrggbb` color. */
    fun rgb(c: String): Triple<Int, Int, Int> =
        Triple(c.substring(1, 3).toInt(16), c.substring(3, 5).toInt(16), c.substring(5, 7).toInt(16))

    /** Fill of a colored shape in the SVG export: a light tint of its color over the shape background (#fdfdfd). */
    fun tint(c: String): String {
        val (r, g, b) = rgb(c)
        fun mix(v: Int) = "%02x".format(Num.round(v * TINT_AMOUNT + 0xfd * 0.84).toInt())
        return "#" + mix(r) + mix(g) + mix(b)
    }
}

/**
 * A region. [size] is, for regions of a state, its extent along the state's region layout (height when
 * stacked, width side by side). The last region takes whatever the others leave; without sizes, the
 * regions share the state equally.
 */
class Region(var id: String = "", var name: String = "", var size: Double? = null) {
    fun copy() = Region(id, name, size)
}

class Vertex(
    var id: String = "",
    var type: VertexType = VertexType.State,
    var name: String = "",
    var parent: String = "",
    var x: Double = 0.0,
    var y: Double = 0.0,
    var w: Double = 0.0,
    var h: Double = 0.0,
) {
    // state
    var regions: MutableList<Region> = mutableListOf()
    /** How the regions of an orthogonal state are arranged; null when never set (stacked). */
    var regionLayout: RegionLayout? = null
    var entry: String = ""
    var exit: String = ""
    var doActivity: String = ""
    var deferrable: MutableList<String> = mutableListOf()
    var invariant: String = ""
    /** Submachine state: path of the referenced state machine's file, relative to this one, e.g. `Payment.fsm`. */
    var submachine: String = ""
    var stereotype: String = ""

    // connectionPointRef: name of the entry/exit point in the submachine's file
    var ref: String = ""
    var pointKind: PointKind = PointKind.Entry

    // comment
    var text: String = ""
    /** Ids of the annotated vertices and transitions (references that name nothing: see [Format]). */
    var anchors: MutableList<String> = mutableListOf()

    /** Diagram color, `#rrggbb`, or empty for the default (see [ElementColors]). */
    var color: String = ""
    /** Colors of items of the state's text, keyed by [ElementColors.ITEM_KEYS]. */
    var itemColors: MutableMap<String, String> = linkedMapOf()
    /**
     * Id of the group the vertex belongs to, or empty, for the diagram: its members move together. Groups are flat,
     * their members share one region, and vertices on a state's border are never grouped (see [FsmModel.normalizeGroups]).
     */
    var group: String = ""

    /** Is it the machine's top state? */
    val isTop: Boolean get() = parent.isEmpty()

    val centerX: Double get() = x + w / 2
    val centerY: Double get() = y + h / 2
    val center: PointD get() = PointD(x + w / 2, y + h / 2)

    fun copy(): Vertex {
        val v = Vertex(id, type, name, parent, x, y, w, h)
        v.regions = regions.mapTo(mutableListOf()) { it.copy() }
        v.regionLayout = regionLayout
        v.entry = entry
        v.exit = exit
        v.doActivity = doActivity
        v.deferrable = deferrable.toMutableList()
        v.invariant = invariant
        v.submachine = submachine
        v.stereotype = stereotype
        v.ref = ref
        v.pointKind = pointKind
        v.text = text
        v.anchors = anchors.toMutableList()
        v.color = color
        v.itemColors = LinkedHashMap(itemColors)
        v.group = group
        return v
    }
}

class Transition(
    var id: String = "",
    var source: String = "",
    var target: String = "",
    var kind: TransitionKind = TransitionKind.External,
) {
    var triggers: MutableList<String> = mutableListOf()
    var guard: String = ""
    var action: String = ""
    /** Protocol state machines only. */
    var precondition: String = ""
    var postcondition: String = ""
    /** Bend points; empty for a straight line. */
    var points: MutableList<PointD> = mutableListOf()
    /** Offset of the label from its default place, or null when it was never moved. */
    var labelOffset: PointD? = null
    /** Diagram color, `#rrggbb`, or empty for the default (see [ElementColors]). */
    var color: String = ""
    /** Colors of the label's items, keyed by [ElementColors.ITEM_KEYS]. */
    var itemColors: MutableMap<String, String> = linkedMapOf()

    fun copy(): Transition {
        val t = Transition(id, source, target, kind)
        t.triggers = triggers.toMutableList()
        t.guard = guard
        t.action = action
        t.precondition = precondition
        t.postcondition = postcondition
        t.points = points.toMutableList()
        t.labelOffset = labelOffset
        t.color = color
        t.itemColors = LinkedHashMap(itemColors)
        return t
    }
}

class FsmModel {
    /** xmi:id of the state machine, used by other files to reference it. */
    var id: String = "sm"
    var kind: MachineKind = MachineKind.Behavioral
    /** The name of the classifier the machine belongs to. */
    var context: String = ""
    var documentation: String = ""
    /** The machine's top state among them ([top]). */
    var vertices: MutableList<Vertex> = mutableListOf()
    var transitions: MutableList<Transition> = mutableListOf()

    /** The machine's top state: the vertex without a parent. */
    val top: Vertex get() = vertices.first { it.isTop }

    /** The machine's name: its top state's. */
    var name: String
        get() = top.name
        set(value) {
            top.name = value
        }

    fun copy(): FsmModel {
        val m = FsmModel()
        m.kind = kind
        m.context = context
        m.documentation = documentation
        m.vertices = vertices.mapTo(mutableListOf()) { it.copy() }
        m.transitions = transitions.mapTo(mutableListOf()) { it.copy() }
        return m
    }

    /** Fills in defaults so partially specified models are safe to use. */
    fun normalize(): FsmModel {
        normalizeGroups()
        val types = vertices.associate { it.id to it.type }
        val composite = vertices.filter { it.regions.isNotEmpty() }.map { it.id }.toSet()
        for (t in transitions) {
            // A state's self-transition is a loop whose bend points are its three corners, or only its
            // far corner: other numbers of free bend points, from older versions, go back to the default loop.
            // A composite state's local one is drawn inside it, along its border, with any bend points.
            val n = t.points.size
            val inside = t.kind == TransitionKind.Local && t.source in composite
            if (t.source == t.target && t.kind != TransitionKind.Internal && !inside && types[t.source] == VertexType.State && (n == 2 || n > 3)) {
                t.points.clear()
                t.labelOffset = null
            }
        }
        return this
    }

    /**
     * Keeps the groups the diagram can show. A group is the vertices sharing a [Vertex.group] id: those on a state's
     * border, and the top state, leave it, and so do those outside the region of its first member (in file order). A
     * group left with fewer than two members is dissolved.
     */
    fun normalizeGroups() {
        val ids = vertices.map { it.id }.toSet()
        val parents = HashMap<String, String>()
        val counts = HashMap<String, Int>()
        for (v in vertices) {
            val border = v.type == VertexType.ConnectionPointRef ||
                ((v.type == VertexType.EntryPoint || v.type == VertexType.ExitPoint) && v.parent in ids)
            if (v.group.isEmpty() || v.isTop || border) {
                v.group = ""
                continue
            }
            val parent = parents[v.group]
            if (parent == null) parents[v.group] = v.parent
            else if (parent != v.parent) {
                v.group = ""
                continue
            }
            counts[v.group] = (counts[v.group] ?: 0) + 1
        }
        for (v in vertices) if (v.group.isNotEmpty() && counts.getValue(v.group) < 2) v.group = ""
    }

    /** Whether the machine can be started by default: an initial pseudostate in every region of its top state that holds states. */
    fun hasDefaultEntry(): Boolean = top.regions.all { r ->
        vertices.any { it.parent == r.id && it.type == VertexType.Initial } ||
            vertices.none { it.parent == r.id && (it.type == VertexType.State || it.type == VertexType.Final) }
    }

    /** The machine's own entry and exit points, its top state's, by name: the machines using it refer to them by name. */
    fun machineConnectionPoints(): List<ConnectionPointInfo> {
        val top = top.id
        return vertices
            .filter { (it.type == VertexType.EntryPoint || it.type == VertexType.ExitPoint) && it.parent == top }
            .map { ConnectionPointInfo(it.name, it.name, if (it.type == VertexType.EntryPoint) PointKind.Entry else PointKind.Exit) }
    }

    companion object {
        fun createDefault(name: String = "StateMachine", kind: MachineKind = MachineKind.Behavioral): FsmModel {
            val m = FsmModel()
            m.kind = kind
            m.vertices.add(Vertex("top", VertexType.State, name, "", 0.0, 0.0, 600.0, 360.0).apply { regions.add(Region("r_root")) })
            m.vertices.add(Vertex("v_init", VertexType.Initial, "", "r_root", 60.0, 100.0, 20.0, 20.0))
            m.vertices.add(Vertex("v_idle", VertexType.State, if (name == "Idle") "Idle1" else "Idle", "r_root", 160.0, 80.0, 140.0, 60.0))
            m.transitions.add(Transition("t_init", "v_init", "v_idle"))
            return m
        }
    }
}

class ConnectionPointInfo(val id: String, val name: String, val kind: PointKind)

/** A state machine found in the project that submachine states can reference. */
class MachineInfo(
    /** Path relative to the referencing file, e.g. `Payment.fsm`. */
    val href: String,
    val name: String,
    /** Path shown to the user (relative to the project when possible). */
    val file: String,
    val points: List<ConnectionPointInfo>,
    /** It can be started by default ([FsmModel.hasDefaultEntry]). */
    val defaultEntry: Boolean = true,
    /** The file, as the project listed it. */
    val path: String = "",
)

/** What is known about a machine referenced by submachine states. */
class SubmachineInfo(
    val found: Boolean,
    val name: String = "",
    val file: String = "",
    val points: List<ConnectionPointInfo> = emptyList(),
    /** It can be started by default ([FsmModel.hasDefaultEntry]). */
    val defaultEntry: Boolean = true,
    /** What entering it leads to at once, seeing into its own submachines ([Validation.atOnceOf]). */
    val atOnce: MachineAtOnce = MachineAtOnce(),
    /** It leads back, directly or through other machines, to the machine being validated: it would contain itself. */
    val recursive: Boolean = false,
)

/** What entering a machine leads to at once, through completion transitions alone, without waiting for an event. */
data class AtOnce(
    /** It may finish: every region of its top state reaches a final state. */
    val finishes: Boolean = false,
    /** The names of its exit points it may leave through. */
    val exits: List<String> = emptyList(),
)

/** [AtOnce] for a machine entered by default, and through each of its entry points (by name). */
data class MachineAtOnce(
    val default: AtOnce = AtOnce(),
    val points: Map<String, AtOnce> = emptyMap(),
)

/** Tree navigation over the flat model. */
class ModelIndex(val model: FsmModel) {
    val vertices = HashMap<String, Vertex>()
    val transitions = HashMap<String, Transition>()
    /** Owner state of each region. */
    val regionOwner = HashMap<String, Vertex>()

    init {
        for (v in model.vertices) {
            vertices[v.id] = v
            for (r in v.regions) regionOwner[r.id] = v
        }
        for (t in model.transitions) transitions[t.id] = t
    }

    fun vertex(id: String?): Vertex? = if (id == null) null else vertices[id]

    fun transition(id: String?): Transition? = if (id == null) null else transitions[id]

    fun isRegion(id: String?): Boolean = id != null && regionOwner.containsKey(id)

    /** Vertices drawn on the border of a state (entry/exit points of a state and connection point references). */
    fun isBorderVertex(v: Vertex): Boolean =
        v.type == VertexType.ConnectionPointRef ||
            ((v.type == VertexType.EntryPoint || v.type == VertexType.ExitPoint) && vertices.containsKey(v.parent))

    fun childrenOf(regionOrStateId: String): List<Vertex> = model.vertices.filter { it.parent == regionOrStateId }

    fun connectionPoints(state: Vertex): List<Vertex> = model.vertices.filter { it.parent == state.id && it.type.isPointType }

    fun outgoing(id: String): List<Transition> = model.transitions.filter { it.source == id }

    fun incoming(id: String): List<Transition> = model.transitions.filter { it.target == id }

    /** The state that directly contains [v] (through a region, or as a connection point). */
    fun ownerState(v: Vertex): Vertex? {
        if (isBorderVertex(v)) return vertex(v.parent)
        return regionOwner[v.parent]
    }

    /** Enclosing states, innermost first. */
    fun ancestors(v: Vertex): List<Vertex> {
        val output = ArrayList<Vertex>()
        val seen = hashSetOf(v.id)
        var o = ownerState(v)
        while (o != null && seen.add(o.id)) {
            output.add(o)
            o = ownerState(o)
        }
        return output
    }

    fun depth(v: Vertex): Int = ancestors(v).size

    fun isInside(v: Vertex, stateId: String): Boolean = ancestors(v).any { it.id == stateId }

    fun descendants(v: Vertex): List<Vertex> = model.vertices.filter { it !== v && isInside(it, v.id) }

    fun initialOf(regionId: String): Vertex? = model.vertices.firstOrNull { it.parent == regionId && it.type == VertexType.Initial }
}
