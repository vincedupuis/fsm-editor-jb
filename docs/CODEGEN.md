# Code Generation

FSM Editor for JetBrains IDEs generates source code with [Jinja](https://jinja.palletsprojects.com/) templates, with the code generator of **`fsm`**, the command-line tool of [fsm-cli](https://github.com/vincedupuis/fsm-cli) (Rust, templates rendered by [MiniJinja](https://github.com/mitsuhiko/minijinja)): the same generator as FSM Editor for VS Code and for Visual Studio. The plugin doesn't reimplement code generation: it runs it through [fsm-editor-common](https://github.com/vincedupuis/fsm-editor-common), which it bundles, and shows the results in the IDE. The same templates therefore produce the same code from IntelliJ IDEA, VS Code, Visual Studio, a terminal (`fsm write`) or a CI build.

Handlebars templates (`.hbs`), which earlier versions used, are no longer supported: the generator refuses them and says so. [Coming from the Handlebars templates](https://github.com/vincedupuis/fsm-cli#coming-from-the-handlebars-templates) shows how to convert one to Jinja.

- [From the IDE](#from-the-ide)
- [From the command line and builds](#from-the-command-line-and-builds)
- [Which generator is used](#which-generator-is-used)
- [Templates and the code model](#templates-and-the-code-model)
- [UML semantics](#uml-semantics)

## From the IDE

Run **Generate Code...** from the diagram toolbar (**Code**), the context menu of a `.fsm` file in the Project view, the context menu of the editor tab, or **Tools › FSM Editor**. A dialog asks for:

1. **The template**: the templates bundled with `fsm` (`ts` and `sml`, as *bundled template*), the last one used, or **Browse...** for any `*.jinja` file.
2. **The output folder.** Generated files are overwritten every time.

The last template, and the last output folder of each machine, are remembered.

The generator reads the files on disk, so open `.fsm` documents with unsaved changes are saved first (Settings › Tools › FSM Editor › *Save .fsm documents before generating code*). Machines used by submachine states are read and validated too, but only the chosen machine is generated.

Results:

- The **FSM Code Generation** tool window shows the command that ran, every file written and the problems. Click a problem to open the file at its line (a state machine opens in the diagram).
- Generation stops when the machine has validation errors. Nothing is written then, and a dialog says why.
- A notification and the status bar report how many files were written, and the new files show up in the Project view.

To generate on a key, assign one to *Generate Code...* in Settings › Keymap (search for "Generate Code").

## From the command line and builds

The bundled program is a single executable without dependencies, in the `cli/<platform>` folder of the plugin's install directory, with the bundled templates in `cli/<platform>/templates`. It's also published for Windows, macOS and Linux on the [fsm-cli releases](https://github.com/vincedupuis/fsm-cli/releases):

```sh
fsm write "models/**/*.fsm" --template ts --out src/generated
```

Exit codes: `0` success, `1` errors in the machines or the template (with `--check`, also files missing or out of date), `2` bad usage. Problems are printed as `file:line: severity: message`, which build logs and CI understand. With `--check`, `fsm write` writes nothing and reports the generated files that are missing, or out of date because their `.fsm` file's model hash has changed since ([details](https://github.com/vincedupuis/fsm-cli#fsm-write)). To generate code on every Gradle build:

```kotlin
val generateStateMachines by tasks.registering(Exec::class) {
    inputs.files(fileTree("models") { include("*.fsm") })
    outputs.dir(layout.buildDirectory.dir("generated/fsm"))
    commandLine("fsm", "write", "models/*.fsm", "-t", "ts", "-o", layout.buildDirectory.dir("generated/fsm").get().asFile.path)
}
```

## Which generator is used

The one bundled with the plugin: fsm-editor-common's sidecar (`cli/<platform>/fsm-editor-common`, `.exe` on Windows; `<platform>` is `darwin-arm64`, `darwin-x64`, `linux-arm64`, `linux-x64` or `windows-x64`), with fsm-cli's templates in `cli/templates`: the generator of the fsm-cli version that fsm-editor-common release was built with. `fsm write` in a terminal or a build uses the `fsm` you install from [fsm-cli's releases](https://github.com/vincedupuis/fsm-cli/releases).

## Templates and the code model

A template is a Jinja file, with optional front matter. One template writes any number of files per machine through `{% filter file("path") %}` blocks. Templates can't run code: every filter and function is built into the generator.

The template language is documented in [fsm-cli's README](https://github.com/vincedupuis/fsm-cli#writing-a-template). The bundled templates, TypeScript (`ts`) and C++17 for Boost.SML (`sml`), the files they write, the [code model](https://github.com/vincedupuis/fsm-cli/blob/main/docs/CODEGEN.md#code-model-reference) the templates receive, and the [semantics of the generated code](https://github.com/vincedupuis/fsm-cli/blob/main/docs/CODEGEN.md#semantics-of-the-generated-code) are documented in [fsm-cli's docs/CODEGEN.md](https://github.com/vincedupuis/fsm-cli/blob/main/docs/CODEGEN.md). Templates in your project are listed in the Generate Code dialog, so you can keep them next to your models.

## UML semantics

The generated code follows UML's run-to-completion semantics, with these choices where UML leaves room or the tool simplifies:

| UML | Generated code |
| --- | --- |
| Conflicting transitions in orthogonal regions: only one fires, and the choice among them isn't specified | Every transition the event fires is picked first, a submachine's included; they fire in region order, a transition after those whose source it leaves: one staying inside fires before one leaving the state that holds the regions, and both fire. Of two that both leave that state only the first fires. |
| An exit point reached from several orthogonal regions acts as a join | The first region to reach it leaves the state. |
| Order of the actions of orthogonal regions isn't specified | Regions are exited and entered in document order. |
| Junction: static conditional branch | Expanded into one transition per path with the guards combined, so a transition only fires when a complete path is enabled. |
| Choice with no enabled branch: ill-formed | The generated code throws an error. |
| Guards on the transitions leaving an entry point | None: all of them are taken, like a fork's, and the validator reports a guard there. |
| A region last exited through its final state, re-entered through history | Default entry, as if there were no history. |
| Protocol violations are left to the implementation | `onConstraintViolation('precondition', …)` when an event finds no transition because a precondition is false. Postconditions are checked after the transition, invariants after every step. |
| Do activities run concurrently with the state | `start…()`/`stop…()` calls. Their end is reported with `activityDone()`, which completes the state. |

The Boost.SML template keeps these semantics: it picks the transitions an event fires, every guard evaluated, before Boost.SML fires them one by one, in that order.

It stops with an error, and nothing is written, where Boost.SML can't express the machine: a transition between top-level regions, a local transition of a state with several regions whose target is in more than one of them, or a local completion transition along with a completion transition leaving the state, and names that would not compile (see fsm-cli's [docs/CODEGEN.md](https://github.com/vincedupuis/fsm-cli/blob/main/docs/CODEGEN.md#the-boostsml-template)).
