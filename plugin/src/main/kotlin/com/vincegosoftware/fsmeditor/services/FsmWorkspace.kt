package com.vincegosoftware.fsmeditor.services

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.DocumentEvent
import com.intellij.openapi.editor.event.DocumentListener
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.fileEditor.FileDocumentManagerListener
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.ProjectRootManager
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.VirtualFileManager
import com.intellij.openapi.vfs.VirtualFileVisitor
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.openapi.vfs.newvfs.events.VFileMoveEvent
import com.intellij.openapi.vfs.newvfs.events.VFilePropertyChangeEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.util.Alarm
import com.vincegosoftware.fsmeditor.FsmDocuments
import com.vincegosoftware.fsmeditor.core.Format
import com.vincegosoftware.fsmeditor.core.FsmModel
import com.vincegosoftware.fsmeditor.core.Hrefs
import com.vincegosoftware.fsmeditor.core.MachineInfo
import com.vincegosoftware.fsmeditor.core.MachineSummary
import com.vincegosoftware.fsmeditor.core.SubmachineInfo
import com.vincegosoftware.fsmeditor.core.SubmachineResolver
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The state machines of the project: lists the *.fsm files submachine states
 * can reference, reads their names and connection points (preferring unsaved
 * text of open documents), and re-syncs every open diagram when any of them
 * changes.
 */
@Service(Service.Level.PROJECT)
class FsmWorkspace(private val project: Project) : Disposable {
    private class Cached(val key: String, val summary: MachineSummary?)

    private val summaries = ConcurrentHashMap<String, Cached>()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val alarm = Alarm(Alarm.ThreadToUse.SWING_THREAD, this)

    init {
        project.messageBus.connect(this).subscribe(VirtualFileManager.VFS_CHANGES, object : BulkFileListener {
            override fun after(events: List<VFileEvent>) {
                if (events.any { it.path.endsWith(".fsm", ignoreCase = true) }) changed()
                layoutRenames(events)
            }
        })
        ApplicationManager.getApplication().messageBus.connect(this).subscribe(FileDocumentManagerListener.TOPIC, object : FileDocumentManagerListener {
            override fun beforeDocumentSaving(document: Document) {
                val file = FileDocumentManager.getInstance().getFile(document) ?: return
                if (!FsmDocuments.isFsm(file) || !ProjectFileIndex.getInstance(project).isInContent(file)) return
                // Once the save is done (later on the UI thread): the files take the machine's name.
                ApplicationManager.getApplication().invokeLater({ followName(file) }, project.disposed)
            }
        })
        EditorFactory.getInstance().eventMulticaster.addDocumentListener(object : DocumentListener {
            override fun documentChanged(event: DocumentEvent) {
                if (FsmDocuments.isFsm(FileDocumentManager.getInstance().getFile(event.document))) changed()
            }
        }, this)
    }

    /**
     * A model file renamed or moved takes its layout file along (`X.fsm.layout`), unless that one was renamed or moved
     * too or the new name has one already.
     */
    private fun layoutRenames(events: List<VFileEvent>) {
        val moves = ArrayList<Triple<VirtualFile, VirtualFile, String>>() // layout file, new folder, new name
        // A layout file renamed or moved in the same batch keeps its own way.
        val touched = events.mapNotNull { it.file }.toSet()
        for (e in events) {
            val file = e.file ?: continue
            if (!FsmDocuments.isFsm(file)) continue
            val (oldFolder, oldName) = when (e) {
                is VFilePropertyChangeEvent -> if (e.propertyName == VirtualFile.PROP_NAME && (e.oldValue as String).endsWith(".fsm", ignoreCase = true)) file.parent to e.oldValue as String else continue
                is VFileMoveEvent -> e.oldParent to file.name
                else -> continue
            }
            val layout = oldFolder?.findChild("$oldName.layout") ?: continue
            if (layout in touched) continue
            val folder = file.parent ?: continue
            if (folder.findChild(file.name + ".layout") != null) continue
            moves.add(Triple(layout, folder, file.name + ".layout"))
        }
        if (moves.isEmpty()) return
        ApplicationManager.getApplication().invokeLater({
            WriteCommandAction.writeCommandAction(project).withName("Rename Layout File").run<RuntimeException> {
                for ((layout, folder, name) in moves) {
                    try {
                        if (!layout.isValid || folder.findChild(name) != null) continue
                        if (layout.parent != folder) layout.move(this, folder)
                        if (layout.name != name) layout.rename(this, name)
                    } catch (_: IOException) {
                        // left as it is: the machine's elements are placed automatically
                    }
                }
            }
        }, project.disposed)
    }

    /**
     * After a save: a machine whose name isn't its files' renames them (`<name>.fsm` and, through [layoutRenames],
     * `<name>.fsm.layout`), and the project's machines that use it as a submachine follow, except those with unsaved
     * changes (named in a warning). Not when a file already has the new name.
     */
    private fun followName(file: VirtualFile) {
        if (!file.isValid || !file.isWritable) return
        val documents = FileDocumentManager.getInstance()
        val document = documents.getCachedDocument(file) ?: return
        if (documents.isDocumentUnsaved(document) || Format.isOldFormat(document.text)) return
        val name = MachineSummary.tryRead(document.text)?.name ?: return
        val current = file.nameWithoutExtension
        if (!VALID_NAME.matches(name) || name == current) return
        val folder = file.parent ?: return
        val group = NotificationGroupManager.getInstance().getNotificationGroup("FSM Editor")
        // A change of case only is the same file on a file system that ignores case.
        if (!name.equals(current, ignoreCase = true)) {
            val taken = folder.findChild("$name.fsm") ?: folder.findChild("$name.fsm.layout")
            if (taken != null) {
                group.createNotification("${file.name} keeps its name: ${taken.name} already exists.", NotificationType.WARNING).notify(project)
                return
            }
        }
        val oldName = file.name
        val from = file.path
        val skipped = ArrayList<String>()
        WriteCommandAction.writeCommandAction(project).withName("Rename State Machine Files").run<RuntimeException> {
            try {
                file.rename(this, "$name.fsm")
            } catch (_: IOException) {
                group.createNotification("$oldName could not be renamed $name.fsm.", NotificationType.ERROR).notify(project)
                return@run
            }
            val to = file.path
            for (other in findMachineFiles()) {
                if (other == file) continue
                val otherDocument = documents.getCachedDocument(other)
                val text = try {
                    otherDocument?.text ?: VfsUtilCore.loadText(other)
                } catch (_: IOException) {
                    continue
                }
                val retargeted = Hrefs.retarget(text, other.path, from, to)
                if (retargeted == text) continue
                if (otherDocument != null && documents.isDocumentUnsaved(otherDocument)) {
                    skipped.add(other.name)
                    continue
                }
                try {
                    if (otherDocument != null) {
                        otherDocument.setText(retargeted)
                        documents.saveDocument(otherDocument)
                    } else {
                        VfsUtil.saveText(other, retargeted)
                    }
                } catch (_: IOException) {
                    skipped.add(other.name)
                }
            }
        }
        if (skipped.isNotEmpty()) {
            group.createNotification("Still using $oldName as a submachine, as they have unsaved changes or can't be written: ${skipped.joinToString(", ")}.", NotificationType.WARNING).notify(project)
        }
    }

    /** Runs [listener] (on the UI thread) whenever a state machine file changes, until [parent] is disposed. */
    fun onAnyMachineChanged(parent: Disposable, listener: () -> Unit) {
        listeners.add(listener)
        Disposer.register(parent) { listeners.remove(listener) }
    }

    private fun changed() {
        alarm.cancelAllRequests()
        alarm.addRequest({ listeners.forEach { it() } }, 150)
    }

    /** Path shown to the user: relative to the project folder when possible. */
    fun display(path: String): String {
        val base = project.basePath?.trimEnd('/') ?: return path
        // Paths from java.io and java.nio use '\' on Windows; the project's base path uses '/'.
        val p = path.replace('\\', '/')
        return if (p.startsWith("$base/")) p.substring(base.length + 1) else path
    }

    /** The *.fsm files of the project (skipping excluded, build output and tool folders). Read action. */
    fun findMachineFiles(): List<VirtualFile> {
        val output = ArrayList<VirtualFile>()
        val index = ProjectFileIndex.getInstance(project)
        val roots = ProjectRootManager.getInstance(project).contentRoots.toMutableList()
        project.basePath?.let { LocalFileSystem.getInstance().findFileByPath(it) }?.let { base ->
            if (roots.none { VfsUtilCore.isAncestor(it, base, false) }) roots.add(base)
        }
        for (root in roots) {
            VfsUtilCore.visitChildrenRecursively(root, object : VirtualFileVisitor<Unit>() {
                override fun visitFile(file: VirtualFile): Boolean {
                    // Lets a write action cancel (and restart) the non-blocking read actions walking a large project.
                    ProgressManager.checkCanceled()
                    if (output.size >= MAX_FILES) return false
                    if (file.isDirectory) {
                        return file == root || (file.name !in SKIPPED_FOLDERS && !index.isExcluded(file))
                    }
                    if (FsmDocuments.isFsm(file) && output.none { it == file }) output.add(file)
                    return true
                }
            })
        }
        return output.sortedBy { it.path.lowercase() }
    }

    /** Summary of a machine file (with the unsaved changes of its model document), cached by document or file modification stamp. Read action. */
    fun summaryOf(file: VirtualFile): MachineSummary? {
        // An href without a file part (`#sm`) resolves to the document's folder.
        if (!file.isValid || file.isDirectory) return null
        val document = FileDocumentManager.getInstance().getCachedDocument(file)
        val key = if (document != null) "d${document.modificationStamp}" else "f${file.modificationStamp}:${file.timeStamp}"
        summaries[file.path]?.let { if (it.key == key) return it.summary }
        val summary = try {
            MachineSummary.tryRead(document?.text ?: VfsUtilCore.loadText(file))
        } catch (_: IOException) {
            null
        }
        summaries[file.path] = Cached(key, summary)
        return summary
    }

    /** Everything validation needs to know about the other machines. Read action. */
    fun resolve(file: VirtualFile, model: FsmModel): Pair<List<MachineInfo>, Map<String, SubmachineInfo>> {
        val summary = { path: String -> file.fileSystem.findFileByPath(path.replace('\\', '/'))?.let { summaryOf(it) } }
        val machines = SubmachineResolver.listMachines(file.path, findMachineFiles().map { it.path }, summary, ::display)
        val submachines = SubmachineResolver.resolve(file.path, model, machines, summary, ::display)
        return machines to submachines
    }

    override fun dispose() {}

    companion object {
        private const val MAX_FILES = 500
        private val VALID_NAME = Regex("[A-Za-z_][A-Za-z0-9_]*")
        private val SKIPPED_FOLDERS = setOf(
            "bin", "obj", "node_modules", "packages", "build", "out", "dist", "target",
            // Tool folders; other hidden folders are searched (as VS Code does).
            ".git", ".svn", ".hg", ".vs", ".vscode", ".idea", ".gradle",
        )

        fun getInstance(project: Project): FsmWorkspace = project.service()
    }
}
