package com.vincegosoftware.fsmeditor.core

enum class Severity {
    Error, Warning, Info;

    val key: String get() = name.lowercase()
}

class Issue(
    /** Id of the offending vertex or transition ("" for the machine itself). */
    val id: String,
    val severity: Severity,
    val message: String,
) {
    override fun toString() = "${severity.key} $id: $message"
}

/**
 * The UML 2.5.1 well-formedness rules that apply to state machines, names and references, the text grammar and
 * reachability: fsm-cli's rules and messages, run by fsm-editor-common ([Common]).
 */
object Validation {
    /** [submachines]: what is known about the machines referenced by submachine states, keyed by href. */
    fun validate(model: FsmModel, submachines: Map<String, SubmachineInfo> = emptyMap()): List<Issue> {
        val r = Common.call("validate", Common.args("model" to ModelJson.write(model), "submachines" to submachinesJson(submachines))) as List<*>
        return r.filterIsInstance<Map<*, *>>().map {
            val severity = when (ModelJson.str(it, "severity")) {
                "error" -> Severity.Error
                "warning" -> Severity.Warning
                else -> Severity.Info
            }
            Issue(ModelJson.str(it, "id"), severity, ModelJson.str(it, "message"))
        }
    }

    /**
     * What entering [model] leads to at once: whether it may finish, and through which exit points it may leave,
     * without waiting for an event (by default, and through each entry point). Given the summaries of its submachines
     * (as for [validate]), it sees into them.
     */
    fun atOnceOf(model: FsmModel, submachines: Map<String, SubmachineInfo> = emptyMap()): MachineAtOnce {
        val r = Common.call("atOnce", Common.args("model" to ModelJson.write(model), "submachines" to submachinesJson(submachines))) as Map<*, *>
        fun one(o: Any?): AtOnce {
            val d = o as? Map<*, *>
            return AtOnce(d?.get("finishes") == true, ModelJson.strings(d, "exits"))
        }
        val points = (r["points"] as? Map<*, *>).orEmpty().entries.associate { (k, v) -> k as String to one(v) }
        return MachineAtOnce(one(r["default"]), points)
    }

    private fun submachinesJson(submachines: Map<String, SubmachineInfo>): String =
        submachines.entries.joinToString(",", "{", "}") { (href, i) ->
            PlainJson.quote(href) + ":" + Common.args(
                "found" to i.found.toString(),
                "name" to Common.str(i.name),
                "defaultEntry" to i.defaultEntry.toString(),
                "atOnce" to atOnceJson(i.atOnce),
                "recursive" to i.recursive.toString(),
                "points" to i.points.joinToString(",", "[", "]") { p ->
                    Common.args("id" to Common.str(p.id), "name" to Common.str(p.name), "kind" to Common.str(if (p.kind == PointKind.Exit) "exit" else "entry"))
                },
            )
        }

    private fun atOnceJson(a: MachineAtOnce): String {
        fun one(x: AtOnce) = Common.args("finishes" to x.finishes.toString(), "exits" to x.exits.joinToString(",", "[", "]") { Common.str(it) })
        return Common.args("default" to one(a.default), "points" to a.points.entries.joinToString(",", "{", "}") { (k, v) -> PlainJson.quote(k) + ":" + one(v) })
    }
}
