# Reference

How to write, reuse, check, store, color and export the state machines of FSM Editor. [UML-CONFORMANCE.md](UML-CONFORMANCE.md) lists what it supports of UML 2.5.1. The file format, rules and messages are the same as in FSM Editor for VS Code and FSM Editor for Visual Studio: the three editors open and save the same files.

- [Text syntax](#text-syntax)
- [The top state](#the-top-state)
- [Submachines and connection point references](#submachines-and-connection-point-references)
- [File format](#file-format)
- [Validation rules](#validation-rules)
- [Colors](#colors)
- [SVG and PNG export](#svg-and-png-export)

## Text syntax

A state machine holds no variables. Behaviors and conditions are calls to functions **without arguments**; the parentheses only mark the call.

| Where | Syntax | Example |
| --- | --- | --- |
| `entry`, `exit`, `do`, transition action | calls separated by `;` | `rewind(); showTime()` |
| Guard, state invariant, pre/postcondition | calls and state tests `in(<state>)` (true while that state of the machine is active) combined with `!`, `&&`, `\|\|` and parentheses | `hasDisc() && !(isJammed() \|\| in(Busy))` |
| Guard on a choice/junction branch (in a protocol state machine, its precondition) | as above, or `else` | `else` |
| Context of the state machine | a name | `DoorController` |
| Trigger | event name; `after(<number><unit>)` with unit `ms`, `s`, `m`, `h`; or `all`, any event the state's other transitions don't name | `play`, `after(500ms)`, `all` |
| Deferrable event | event name (not `all`) | `play` |

A transition label combines them as `event, after(2s) [isReady() && !isBusy()] / doIt(); log()`. For protocol state machines it is `[isOpen()] event / [isClosed()]`: a protocol transition has a precondition instead of a guard, and no action.

The names in these fields (events, behaviors, conditions, stereotypes, the context) are letters a-z or A-Z, digits and `_`, and must not start with a digit: generated code uses them as they are. The names of states and other elements, documentation and comments can be in any language. Decimal times such as `after(1.5s)` are accepted, and so is zero, `after(0s)`, taken as soon as the state is entered.

Variables, arguments, comparisons, dotted names and change events (`when(...)`) are not accepted. The editor refuses them when you enter them: the field turns red and nothing is saved. Files edited as text are checked by the validator. The grammar is fsm-cli's ([`src/expressions.rs`](https://github.com/vincedupuis/fsm-cli/blob/main/src/expressions.rs)).

## The top state

The state around the whole diagram is the machine itself: its **top state**, a composite state with the machine's name, which holds everything else (see [UML-CONFORMANCE.md](UML-CONFORMANCE.md)).

- It can have what any composite state can: several regions, behaviors, deferrable events, an invariant, internal transitions, transitions to itself and to what it holds, histories in its regions, colors. Its properties are shown with the state machine's, when it is selected or when nothing is.
- The entry and exit points on its border are the machine's own, which a [submachine state](#submachines-and-connection-point-references) refers to.
- It can't be deleted, cut, copied or extracted. What is added outside it goes into it, and it grows.
- When all its regions have reached a final state, the machine finishes, unless a completion transition of the top state is taken.
- The diagram of a file of an earlier version gets its top state automatically, around what is drawn, with the machine's points on its border.

## Submachines and connection point references

1. In the machine you will reuse (for example `Payment.fsm`), place **entry and exit points on the border of the [top state](#the-top-state)** (dropped anywhere outside the other states, they go there). These are the state machine's own connection points; name them (`retry`, `failed`, …) so they are easy to recognise.
2. In the machine that uses it (for example `Order.fsm`), add a **Submachine State** and pick `Payment` in *Referenced state machine*. The list shows every state machine in the project's content roots (excluded folders and build output such as `build`, `out` or `node_modules` are skipped).
3. Select the submachine state. The properties panel lists the entry and exit points found in `Payment.fsm`: click **Add** or **Add all references**. You can also drop an Entry Point, Exit Point or Connection Point Ref tool on the state's border.
4. Draw transitions **into** entry references and **out of** exit references.

**Extract to Submachine** does this from existing elements: select elements of one region, or one composite state, right-click and choose *Extract to Submachine…*, then name the new machine. It is saved next to the current file, as its two files.

- Several elements move with their contents, the transitions between them, and the comments and groups among them. A submachine state covering their bounding box takes their place. If the region's initial pseudostate moves, the region gets a new one, to the submachine state.
- A composite state with one region selected alone: its contents move, and the state becomes the submachine state, keeping its name, behaviors, transitions and place. Its own entry and exit points become the new machine's, with references in their place. A composite state with several regions moves whole instead, like several elements, since the new machine has one region.
- A transition crossing the boundary is split at a connection point, keeping its trigger, guard and action on its source's side. An incoming one goes to an entry reference, then from the new machine's entry point to its target; an outgoing one goes to an exit point of the new machine, then from the exit reference to its target. There is one entry point per inner target and one exit point per outer target, named `to<Target>`. An incoming transition to the target of the new machine's initial transition (without guard or action) goes to the submachine state itself.
- It isn't available, and the menu item's tooltip says why, for the top state, points on a state's border selected without their state, local transitions crossing the boundary and history pseudostates at either end of a crossing transition.
- Undo restores the current machine but keeps the new files.

The submachine is referenced by the path of its file (`"submachine": "Payment.fsm"`, relative to this file), and its connection points by their names (`"points": [{ "name": "retry", "type": "entryPoint" }]` on the submachine state). Renaming the other machine keeps the reference working; renaming one of its points, or moving or renaming its file, breaks the references, and the validator reports them. When the new machine's name is a name it holds (a state extracted whole), *Extract to Submachine* proposes `<Name>Machine` instead: names are unique in a machine. The references stay in sync with that file, including unsaved edits to it. See [`examples/Order.fsm`](../examples/Order.fsm) and [`examples/Payment.fsm`](../examples/Payment.fsm).

## File format

A machine is two JSON files side by side: `Name.fsm`, the model, and `Name.fsm.layout`, its drawing. The model file's format is described in full in [fsm-cli's README](https://github.com/vincedupuis/fsm-cli#the-fsm-file-format), with its JSON Schema (`schemas/fsm.schema.json` there); the layout file's [below](#the-layout-file) and in [fsm-cli's README](https://github.com/vincedupuis/fsm-cli#the-fsmlayout-file-format), with its JSON Schema (`schemas/fsm-layout.schema.json` there). The Text tab of `.fsm` files and the text editor of `.fsm.layout` files use both schemas. In short:

- The model file holds the machine (its `name`, `type`, `context`, `documentation`, and the fields of its top state) and nothing about the drawing, without ids: elements are identified by their names, unique in the machine. A transition is written inside its source, with its `type`, `trigger`, `guard`, `action` (UML's effect), `precondition`, `postcondition` and `target`, a reference: an element's name, `<owner>.<point>`, `<owner>.history` or `<owner>.deepHistory`. A region's initial pseudostate is `"initial": { "target": … }`, its history pseudostates `"history"` and `"deepHistory"`. A state with several regions has `"regions": [{ "name": …, … }]`; a state with one unnamed region holds that region's fields itself, and a named one goes in `regions` too. A comment's anchors name the machine by its name, a region by its name, an initial pseudostate as `<owner>.initial`. A submachine state has `"submachine": "Payment.fsm"` and its points are the submachine's, by name.
- The layout file mirrors the model file (the same nesting and names) and holds positions, sizes, region sizes and layout, bend points, label positions, colors and groups. Positions are relative to the owning state, bend points to the innermost state containing both ends of their transition, numbers rounded to 0.1: moving a state changes its own position only. A transition's entry is found under its source by its trigger and target (the events it names, however the trigger is spaced), then by order among identical ones: a transition with nothing to store gets an entry anyway when a later one with the same trigger and target has one. An initial or history pseudostate's color is its transition's. Renaming or moving a model file in the IDE renames or moves its layout file with it. Saving a machine whose name isn't its file's renames both files after it (`Checkout.fsm`, `Checkout.fsm.layout`), unless a file already has that name, and changes the submachine paths of the machines using it in the project, except those with unsaved changes, which a warning names.
- Both files are written deterministically: reading a file the editor wrote and writing it again gives the same bytes.

The editor never drops or guesses anything in the model. A file that isn't valid JSON, or has the wrong shape (a missing or unknown field, a value of the wrong kind, a newer format), isn't drawn: its problems are listed with their lines, with *Open as Text*. A file of the right shape with a wrong meaning (a reference that names nothing, a name used twice) is drawn, its problems are validation errors, and it is saved back as it was; a transition whose target doesn't exist ends in a marker, and can be retargeted or deleted. An unreadable layout file gives automatic places and a warning, and is replaced only if you confirm at the first change of the diagram. When the two files disagree, an element without a layout entry is placed automatically beside the others of its region (the same way on every open; a message says how many), and a layout entry that matches nothing is dropped at the next save. A reference that names nothing (a target, a comment's anchor) is kept, and names its element again once one with that name exists. Opening a file never changes it, and doesn't mark it as changed (an old file, or one with merge conflicts, included: the IDE doesn't save it).

**Model hash.** The code generator computes a model hash from the model file, and the bundled templates write it in the header of every generated file of a machine, which is how `fsm write --check` finds generated files that are out of date. It is computed from the model's content, the JSON value without `$schema` (the first 16 hex digits of the SHA-256 of its canonical form: compact, fields sorted by name), so reformatting, reordering fields or changing escapes doesn't change it, and the layout file has no part in it.

**Files of earlier versions.** Until 0.6, a `.fsm` file was XMI 2.5.1 with the UML model and a UML DI diagram in one file. The editor still reads them, and converts one at its first change: the model file becomes JSON and the layout file is created, and when it is saved, the files linked to it by submachine states (the machines it uses and those using it, transitively) are converted too, as their point references go from ids to names. Unnamed elements get generated names, a name used twice gets a number (`Idle2`), spaces, `*` and `.` in names, and in the machine's context, become `_`, and what the format can't hold (names of initial and history pseudostates and of a state's only region, the size of a pseudostate, a second initial pseudostate in a region, a transition to an initial pseudostate, …) is left out: a message lists every file converted, every rename and every loss. A file nobody changes stays in the old format. The `fsm` command refuses old files.

### The layout file

`<Name>.fsm.layout` holds the drawing: positions and sizes, the arrangement and sizes of regions, bend points and label positions of transitions, colors, groups. It mirrors the model file, with the same nesting, names and order:

| Object | Fields |
| --- | --- |
| top level | `version` (`1`, required, first; earlier files name it `format`), then the top state: `x`, `y`, `width`, `height`, `color`, `itemColors`, `regionLayout`, `transitions`, `points`, then the region fields or `regions` |
| region fields | `initial`, `history`, `deepHistory` (each `x`, `y`, `group`, and for its arrow `bends`, `label`, `color`, `itemColors`), `elements` |
| item of `regions` (several regions, or a named single one) | `name`, `size` (its extent along its state's region layout, with several), then the region fields |
| element | `name`, `x`, `y`, `width`, `height` (states, comments, forks and joins: the others have a fixed size), `color`, `itemColors`, `group`, `regionLayout` (`"horizontal"` or `"vertical"`), `transitions`, `points`, then the region fields or `regions` |
| point | `name`, `x`, `y`, `color`, `itemColors`, `transitions` |
| transition, under its source | `trigger` and `target` (as in the model file: they identify it), `bends` (list of `{ "x", "y" }`), `label` (`{ "x", "y" }`, from the middle of the line), `color`, `itemColors`. A transition has an entry only when it has something to store. |

`itemColors` gives items their own colors (`#rrggbb`), keyed by the model file's field names (see [fsm-cli's README](https://github.com/vincedupuis/fsm-cli#the-fsm-file-format)): `background` (a composite state's regions), `entry`, `exit`, `do`, `defer`, `invariant`, `trigger`, `guard`, `action`, `precondition`, `postcondition`.

What keeps diffs small:

- Every object is written one field per line, except an object holding only `x` and `y` (a bend point, a `label`, a bare position), which is one line: two people changing different elements don't touch adjacent lines.
- `x` and `y` are relative to the top-left corner of the owning state; a point's position is relative to its state, and the top state's is its place in the diagram. Bend points are relative to the top-left corner of the innermost state containing both ends of the transition (the state itself for a transition between a state and what it contains, or a self-transition). Moving a state changes its own `x` and `y` only; moving one end of a transition changes nothing in the transition's entry.
- Numbers are rounded to 0.1. Saving rewrites nothing that didn't change: reading the two files and writing them again gives the same bytes.

## Validation rules

Problems found by the validator show up in the diagram's status bar, on the offending elements, and in the Text tab and the Problems tool window of the IDE.

Beyond the [text syntax](#text-syntax), the validator checks the following. Every rule of the validator is an error (✕): a machine that passes them never throws, gets stuck or depends on an arbitrary choice when its generated code runs. Rules marked *(tool)* aren't UML constraints: they come from the tool's own design or are quality checks.

**Structure**
- ✕ The machine's context, when it has one, is a name. A protocol state machine has one.
- ✕ Every element, region (of a state with several; a single region may have one, which follows the same rules) and point has a name, without spaces or `.` and with `*` only at its end; names are unique in the machine, and point names on their state, which they can't name `initial`, `history` or `deepHistory`. *(tool)* Every vertex is in a known region, or on the border of a state when it's a connection point.
- ✕ A transition's target exists: a reference that names nothing is an error (the diagram draws the transition ending in a marker). A comment anchor that matches nothing is not a problem: its dashed line isn't drawn. A comment can be attached to an element, a transition, a region (its line goes to the region's area) or the machine (no line).
- ✕ A region contains at most one initial pseudostate, one shallow history and one deep history.
- ✕ A region entered by default has an initial pseudostate when it contains states: the regions of a state targeted on its border, the other regions of a state entered in one of them (directly, or by a fork or an entry point that doesn't reach them), a history's region with nothing to restore and no default transition, the regions of a state a history restores, and the top state's regions (when the machine has no entry points of its own, or those its entry points don't reach).
- ✕ A submachine state entered by default (targeted on its border, or restored by a shallow history) uses a machine that has an initial pseudostate: one without is entered through its entry points only.
- ✕ A submachine state cannot also own regions.

**Pseudostates and final states**
- ✕ Initial: a target (an `initial` without one, as a just-dropped initial pseudostate is saved, is an error), exactly one outgoing transition, no guard on it, and no incoming transitions. Its transition ends inside its region, on every branch (through junctions and choices): leaving it, the region would start again and again. ✕ A history pseudostate's default transition with an action has a target.
- ✕ Final state: no outgoing transitions, regions or entry/exit/do behaviors.
- ✕ Terminate: no outgoing transitions.
- ✕ History: at most one outgoing (default) transition, which ends inside its region, on every branch.
- ✕ Fork: exactly one incoming and at least two outgoing transitions, which target states and have no guards (preconditions, in a protocol state machine) or triggers. ✕ Every two targets are in different regions of the innermost state containing both.
- ✕ Join: at least two incoming transitions, which come from states and have no guards (preconditions, in a protocol state machine) or triggers, and exactly one outgoing transition. ✕ Every two sources are in different regions of the innermost state containing both.
- ✕ Choice and junction: at least one incoming and one outgoing transition, and at most one `[else]` branch. With several branches, each needs a guard (in a protocol state machine, a precondition). ✕ A choice has an `[else]` branch (unless one of its branches has no guard): it is evaluated after its source was left, and with no branch to take the machine would be stuck. So does a junction or a state's exit point reached after a choice or an exit reference, or after an initial pseudostate, a history pseudostate's default transition, one of the machine's entry points or a join: there is no state to stay in. Elsewhere a junction without one doesn't fire when no guard holds.
- ✕ Transitions leaving a pseudostate have no triggers.
- ✕ Junctions, choices, forks, history pseudostates and the entry and exit points of states don't form a cycle of transitions without a state: a compound transition going around it would never end, and UML's compound transitions are acyclic.
- ✕ Completion transitions (transitions without a trigger) don't form a cycle, guarded or not: a state that completes at once (a simple state without a do activity, a composite state whose regions all reach a final state at once, or a submachine state whose submachine finishes at once) and whose completion transitions lead back to it would be left and entered again forever, without waiting for an event. So would a submachine that leaves at once through an exit point whose transitions lead back into it. A do activity, or a transition waiting for an event, breaks the cycle.

**Entry points, exit points and connection point references**
- ✕ Entry and exit points are on the border of a state (the machine's own, of its top state), never on a submachine state. ✕ They are only on composite states.
- ✕ Transitions leaving an entry point are local. Transitions leaving a state's entry point stay inside the state, one into each of its regions at most, or go to the state's own border (its regions start by default) or to one of its exit points (the state is entered and left at once; it is then the entry point's only transition). Transitions entering a state's exit point come from inside the state or from the state itself. Transitions leaving a state's exit point leave the state, or go back to the state itself or to one of its entry points.
- ✕ Transitions leaving an entry point have no guards (preconditions, in a protocol state machine): all of them are taken.
- ✕ The machine's own entry points have an outgoing transition. A submachine state using the machine enters it through them; a transition to one from inside leaves the top state and enters it again. The machine's exit points have no outgoing transitions. ✕ A state's exit point that transitions enter has an outgoing transition.
- ✕ The transitions leaving a state's exit point, and those leaving an exit reference, are branches, as a junction's: with several, each needs a guard (in a protocol state machine, a precondition), and at most one is `[else]`. ✕ An exit reference's need an `[else]` branch (unless one has no guard): they are tested once the submachine has left.
- An exit point can be entered from several orthogonal regions, with triggers and guards: the first region to reach it leaves the state (UML makes it a join).
- ✕ A connection point reference is on the border of a submachine state and names an entry or exit point of the referenced machine (by its name), with the matching direction. ✕ Each point is referenced at most once per state.
- ✕ Entry references only receive transitions, and those come from outside the submachine state, from the state itself or from one of its exit references. Exit references only have outgoing transitions. ✕ An exit reference has an outgoing transition: without one, the machine would have nowhere to go when the submachine leaves through it.
- ✕ The referenced state machine file exists and contains the referenced machine. ✕ A machine doesn't use itself as a submachine, directly or through other machines.

**Transitions**
- ✕ Source and target exist. Comments are not connected by transitions.
- ✕ An internal transition starts and ends on the same state. A local transition goes from a composite state (or entry point) to a vertex it contains or to the state itself (its regions start again by default, without the state's exit and entry), not to one of its entry points.
- ✕ A transition doesn't go from one orthogonal region of a state to another.
- ✕ Time triggers are only on transitions leaving a state *(tool)*.
- The editor offers triggers only on transitions leaving a state and not entering a join, and guards (preconditions, in a protocol state machine) only where they count: not on transitions leaving a fork or an entry point, or entering a join. It draws no transition these rules refuse.
- ✕ A state doesn't have two transitions on the same trigger without guards (preconditions, in a protocol state machine), nor several completion transitions without guards: which one fires would be arbitrary.
- ✕ States in orthogonal regions of a state don't take the same event without guards (`all` takes every event) when both leave the state, to different targets or with different actions: only the first would fire. When one leaves the state and the other stays inside, both fire, the one staying first.
- ✕ A state test `in(<state>)` names a state of the machine.

**Protocol state machines**
- ✕ States have no entry/exit/do behaviors, and transitions have no actions.
- ✕ No shallow or deep history pseudostates.
- ✕ Transitions have no guards: a precondition takes the guard's place, and on a branch (of a choice, a junction, a state's exit point or an exit reference) it selects the branch (it can be `else` there only).
- ✕ A behavioral machine's transitions have no preconditions or postconditions.
- The editor doesn't offer what a protocol state machine can't have: history pseudostates, entry/exit/do behaviors, guards and actions. A machine's kind is chosen when it is created; the `type` of its model file changes it, and then what the other kind can't have is reported.

**Reachability** *(tool)*
- ✕ Every state can be entered, starting from the initial pseudostates of the top state's regions and the machine's own entry points.

**Layout** *(tool, diagram editor only)*
- ⚠ Elements don't overlap, except a state and what it contains. Comments, transitions and labels don't count, nor a point on its own state's border. The diagram editor shows this warning; the Problems view and code generation don't.

## Colors

An element's color draws its outline, filled marks and text and tints its fill (for a composite state, only the header above its regions: its background color tints the regions), and an item's color (an internal activity, the invariant, or a line of a transition label) overrides it for that text. An internal transition in its state's compartment takes a single color. Selection and problem highlights replace the outline color while they're shown.

## SVG and PNG export

*Export as SVG* writes a standalone drawing of the diagram, unsaved changes included, as `fsm export` of the `fsm` command-line tool draws the machine's files: cropped to its content, in a light theme whatever the editor theme. *Export as PNG* writes the same drawing as an image at twice its size, or smaller when a side would exceed 16384 pixels, its text in the font that comes with `fsm` (Arial's widths), whatever the computer's fonts; characters that font lacks, such as Chinese, come from the computer's fonts.

The title of the SVG is the machine's name.
