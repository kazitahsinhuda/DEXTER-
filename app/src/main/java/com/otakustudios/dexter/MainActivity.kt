package com.otakustudios.dexter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.RadioButton
import android.widget.RadioGroup
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import android.widget.ScrollView
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val bg = 0xFF212121.toInt()
    private val panel = 0xFF2B2B2B.toInt()
    private val panel2 = 0xFF303030.toInt()
    private val textColor = 0xFFECECEC.toInt()
    private val muted = 0xFFAAAAAA.toInt()
    private val accent = 0xFFD6D6D6.toInt()
    private val green = 0xFF72C69A.toInt()
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var status: TextView
    private var tab = "Chat"
    private var apiBase = ""
    private var apiToken = ""
    private var aiProvider = "core"
    private var aiModel = "openai/gpt-oss-20b"
    private var aiBase = "https://api.groq.com/openai/v1"
    private var aiApiKey = ""
    private var conversationId = ""
    private var projectTreeUri: Uri? = null
    private var taskInput: EditText? = null
    private var composer: EditText? = null
    private var proposal: JSONObject? = null
    private var latestPlan: JSONObject? = null
    private var teamReview: JSONObject? = null
    private var currentTask = ""
    private val messages = mutableListOf<Pair<String, String>>()
    private val projectFiles = linkedMapOf<String, ProjectFile>()
    private val snapshotAtProposal = mutableMapOf<String, String>()

    data class ProjectFile(val name: String, val uri: Uri, var source: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("dexter", MODE_PRIVATE)
        apiBase = prefs.getString("api_base", "") ?: ""
        apiToken = prefs.getString("api_token", "") ?: ""
        aiProvider = prefs.getString("ai_provider", "core") ?: "core"
        aiModel = prefs.getString("ai_model", "openai/gpt-oss-20b") ?: "openai/gpt-oss-20b"
        aiBase = prefs.getString("ai_base", "https://api.groq.com/openai/v1") ?: "https://api.groq.com/openai/v1"
        aiApiKey = try { decryptSecret(prefs.getString("ai_api_key", "") ?: "") } catch (_: Exception) { "" }
        projectTreeUri = prefs.getString("project_tree_uri", null)?.let { Uri.parse(it) }
        conversationId = prefs.getString("conversation_id", "") ?: ""
        val saved = prefs.getString("messages", null)
        if (saved != null) try {
            val arr = JSONArray(saved)
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                messages.add(item.getString("role") to item.getString("content"))
            }
        } catch (_: Exception) {}
        buildShell()
        render()
        if (apiBase.isNotBlank()) checkConnection(false)
        projectTreeUri?.let { loadProjectFolder(it) }
    }

    private fun buildShell() {
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(12), dp(14), dp(12))
            setBackgroundColor(0xFF171717.toInt())
        }
        val brand = TextView(this).apply {
            text = "◈  Dexter"
            textSize = 21f
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(42), 1f))
        status = TextView(this).apply {
            text = "● Not connected"
            textSize = 11f
            setTextColor(muted)
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(status)
        top.addView(action("⚙", false) { showSettings() })
        root.addView(top)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(8))
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(0xFF171717.toInt())
        }
        listOf("Chat", "Build", "Files").forEach { label ->
            val b = TextView(this).apply {
                text = if (label == tab) "●  " + label else label
                textSize = 13f
                gravity = Gravity.CENTER
                setTextColor(if (label == tab) textColor else muted)
                setPadding(dp(12), dp(12), dp(12), dp(12))
                setOnClickListener { tab = label; render() }
            }
            nav.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f))
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun render() {
        if (tab == "Build") currentTask = taskInput?.text?.toString() ?: currentTask
        content.removeAllViews()
        when (tab) {
            "Chat" -> renderChat()
            "Build" -> renderBuild()
            else -> renderFiles()
        }
    }

    private fun renderChat() {
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(12)) }
        if (messages.isEmpty()) {
            list.addView(label("Your workspace, your rules.", 23f, textColor, true))
            list.addView(label("I'm Dexter. Ask me anything, or switch to Build to work on a project.", 14f, muted))
            list.addView(space(18))
            list.addView(infoCard("What I can do", "Chat • plan projects • inspect source files • propose code • review diffs • apply only after your approval"))
        } else {
            messages.forEach { (role, body) -> addBubble(list, role, body) }
        }
        scroll.addView(list)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val composerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = rounded(panel, 26)
        }
        composerRow.addView(action("+", true) { showPlusMenu(composerRow) })
        composer = EditText(this).apply {
            hint = "Message Dexter"
            setHintTextColor(muted)
            setTextColor(textColor)
            textSize = 15f
            minLines = 1
            maxLines = 4
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = null
        }
        composerRow.addView(composer, LinearLayout.LayoutParams(0, -2, 1f))
        composerRow.addView(action("🎙", false) { startVoice() })
        composerRow.addView(action("↑", true) { sendChat() })
        content.addView(composerRow)
    }

    private fun renderBuild() {
        content.addView(label("Build with Dexter", 22f, textColor, true))
        content.addView(label("Describe the change. Add the files Dexter is allowed to work on.", 13f, muted))
        content.addView(space(10))
        val task = EditText(this).apply {
            hint = "Example: Add touch controls to my Snake game..."
            setText(currentTask)
            setHintTextColor(muted); setTextColor(textColor); textSize = 15f
            minLines = 3; maxLines = 6; gravity = Gravity.TOP
            setPadding(dp(12), dp(12), dp(12), dp(12)); background = rounded(panel, 14)
        }
        taskInput = task
        content.addView(task, LinearLayout.LayoutParams(-1, -2))
        content.addView(space(10))
        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(action("Plan", true) { runPlan() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        buttons.addView(action("Inspect", false) { runInspect() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        buttons.addView(action("Generate code", true) { runProposal() }, LinearLayout.LayoutParams(0, dp(46), 1f))
        content.addView(buttons)
        content.addView(space(6))
        content.addView(action("Run 3-specialist team review", false) { runTeamReview() })
        content.addView(space(10))
        val scroll = ScrollView(this)
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        latestPlan?.let { plan ->
            results.addView(infoCard("Plan", plan.optString("summary")))
            val steps = plan.optJSONArray("steps") ?: JSONArray()
            for (i in 0 until steps.length()) results.addView(label((i + 1).toString() + ". " + steps.optString(i), 13f, textColor))
        }
        teamReview?.let { team ->
            results.addView(infoCard("Team review", team.optString("summary")))
            val agents = team.optJSONArray("agents") ?: JSONArray()
            for (i in 0 until agents.length()) {
                val agent = agents.getJSONObject(i)
                results.addView(infoCard(agent.optString("role"), agent.optString("response")))
            }
        }
        proposal?.let { p ->
            results.addView(infoCard("Code proposal • " + p.optString("status"), p.optString("summary")))
            val changes = p.optJSONArray("changes") ?: JSONArray()
            for (i in 0 until changes.length()) {
                val item = changes.getJSONObject(i)
                results.addView(infoCard(item.optString("path"), item.optString("rationale")))
                results.addView(codeBlock(item.optString("unified_diff")))
            }
            if (p.optString("status") == "proposed") {
                results.addView(action("Approve & apply changes", true) { approveAndApply() })
                results.addView(action("Reject proposal", false) { rejectProposal() })
            } else {
                results.addView(label("Status: " + p.optString("status"), 13f, green))
            }
        }
        scroll.addView(results)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun renderFiles() {
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        list.addView(label("Project files", 22f, textColor, true))
        list.addView(label("Choose the source files Dexter may inspect and propose edits for. Nothing outside this list is changed.", 13f, muted))
        list.addView(space(10))
        list.addView(action("+  Add project folder", true) { openFolder() })
        list.addView(action("Add individual files", false) { openFiles() })
        list.addView(space(8))
        if (projectFiles.isEmpty()) {
            list.addView(infoCard("No files selected", "Tap Add files. Choose source files from your phone or cloud drive."))
        } else {
            projectFiles.forEach { (name, file) ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(12), dp(8), dp(8), dp(8)); background = rounded(panel, 12)
                }
                val info = label(name + "\n" + file.source.length + " characters", 13f, textColor)
                card.addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                card.addView(action("×", false) { projectFiles.remove(name); render() })
                list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
            list.addView(label(projectFiles.size.toString() + " file(s) ready", 12f, green))
            list.addView(action("Inspect selected files", false) { runInspect() })
        }
        list.addView(space(12))
        list.addView(infoCard("Safety", "Dexter can only propose edits to selected files. Before applying, it checks that the files have not changed since the proposal was created."))
        scroll.addView(list)
        content.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun showPlusMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add("Add project folder").setOnMenuItemClickListener { openFolder(); true }
        menu.menu.add("Add individual files").setOnMenuItemClickListener { openFiles(); true }
        menu.menu.add("New chat").setOnMenuItemClickListener {
            messages.clear()
            conversationId = ""
            getSharedPreferences("dexter", MODE_PRIVATE).edit().remove("conversation_id").putString("messages", "[]").apply()
            render()
            true
        }
        menu.menu.add("Server settings").setOnMenuItemClickListener { showSettings(); true }
        menu.show()
    }

    private fun sendChat() {
        val message = composer?.text?.toString()?.trim().orEmpty()
        if (message.isBlank()) return
        addMessage("user", message)
        composer?.setText("")
        render()
        if (aiProvider == "core") {
            if (!requireConnection()) return
            val body = JSONObject().put("message", message)
            if (conversationId.isNotBlank()) body.put("conversation_id", conversationId)
            request("POST", "/v1/chat", body) { result, error ->
                if (error != null) addMessage("assistant", "I couldn't reach Dexter Core: " + error)
                else {
                    conversationId = result!!.optString("conversation_id")
                    getSharedPreferences("dexter", MODE_PRIVATE).edit().putString("conversation_id", conversationId).apply()
                    addMessage("assistant", result.optString("reply"))
                    status.text = "● Core connected"; status.setTextColor(green)
                }
                render()
            }
        } else requestProviderChat(message)
    }

    private fun addMessage(role: String, body: String) {
        messages.add(role to body)
        val arr = JSONArray()
        messages.takeLast(100).forEach { arr.put(JSONObject().put("role", it.first).put("content", it.second)) }
        getSharedPreferences("dexter", MODE_PRIVATE).edit().putString("messages", arr.toString()).apply()
    }

    private fun runPlan() {
        val task = taskInput?.text?.toString()?.trim().orEmpty()
        if (task.length < 3) { toast("Describe what you want to build first."); return }
        if (!requireConnection()) return
        val manifest = JSONArray()
        projectFiles.values.forEach { manifest.put(JSONObject().put("path", it.name).put("size", it.source.toByteArray().size)) }
        val body = JSONObject().put("task", task).put("project_context", "Selected files: " + projectFiles.size)
            .put("files", manifest)
        request("POST", "/v1/agent/plan", body) { result, error ->
            if (error != null) toast("Plan failed: " + error)
            else { latestPlan = result; render() }
        }
    }

    private fun runTeamReview() {
        val task = taskInput?.text?.toString()?.trim().orEmpty()
        if (task.length < 3) { toast("Describe the project task first."); return }
        if (projectFiles.isEmpty()) { toast("Add a project folder or source files first."); return }
        if (!requireConnection()) return
        val files = JSONArray()
        projectFiles.values.forEach { files.put(JSONObject().put("path", it.name).put("content", it.source)) }
        val body = JSONObject().put("task", task).put("project_name", "My project")
            .put("files", files).put("allow_new_files", projectTreeUri != null)
        request("POST", "/v1/agent/team-review", body) { result, error ->
            if (error != null) toast("Team review failed: " + error)
            else { teamReview = result; render() }
        }
    }

    private fun runInspect() {
        if (projectFiles.isEmpty()) { toast("Add project files first."); return }
        if (!requireConnection()) return
        val files = JSONArray()
        projectFiles.values.forEach { files.put(JSONObject().put("path", it.name).put("content", it.source)) }
        val body = JSONObject().put("project_name", "My project").put("files", files)
        request("POST", "/v1/workspace/inspect", body) { result, error ->
            if (error != null) toast("Inspection failed: " + error)
            else {
                val summary = "Files: " + result!!.optInt("file_count") + " • Total bytes: " + result.optInt("total_bytes") +
                    "\nDirectories: " + (result.optJSONArray("directories")?.toString() ?: "none")
                AlertDialog.Builder(this).setTitle("Workspace inspection").setMessage(summary).setPositiveButton("OK", null).show()
            }
        }
    }

    private fun runProposal() {
        val task = taskInput?.text?.toString()?.trim().orEmpty()
        if (task.length < 3) { toast("Describe the code change first."); return }
        if (projectFiles.isEmpty()) { toast("Add project files first."); return }
        if (projectFiles.size > 40 || projectFiles.values.sumOf { it.source.toByteArray().size } > 500_000) {
            toast("Select up to 40 files and keep the total under 500 KB."); return
        }
        if (!requireConnection()) return
        val files = JSONArray()
        projectFiles.values.forEach { files.put(JSONObject().put("path", it.name).put("content", it.source)) }
        val body = JSONObject().put("task", task).put("project_name", "My project").put("files", files).put("allow_new_files", projectTreeUri != null)
        request("POST", "/v1/agent/propose", body) { result, error ->
            if (error != null) toast("Code generation failed: " + error)
            else {
                proposal = result
                snapshotAtProposal.clear()
                projectFiles.forEach { (name, file) -> snapshotAtProposal[name] = file.source }
                tab = "Build"
                render()
            }
        }
    }

    private fun approveAndApply() {
        val p = proposal ?: return
        val id = p.optString("proposal_id")
        val changes = p.optJSONArray("changes") ?: JSONArray()
        if (changes.length() == 0) { toast("There are no file changes to apply."); return }
        AlertDialog.Builder(this)
            .setTitle("Apply these changes?")
            .setMessage("Dexter will replace " + changes.length() + " selected file(s). Original contents are checked first and kept for rollback.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Approve & apply") { _, _ ->
                try {
                    validateProposalFiles(p)
                    request("POST", "/v1/agent/proposals/" + id + "/approve", JSONObject()) { approved, error ->
                        if (error != null) toast("Approval failed: " + error)
                        else applyLocalFiles(approved ?: p)
                    }
                } catch (e: Exception) {
                    toast("Nothing was approved or changed: " + e.message)
                }
            }.show()
    }

    private fun validateProposalFiles(p: JSONObject) {
        val changes = p.optJSONArray("changes") ?: JSONArray()
        for (i in 0 until changes.length()) {
            val change = changes.getJSONObject(i)
            val name = change.getString("path")
            val file = projectFiles[name]
            if (file != null) {
                val expected = snapshotAtProposal[name] ?: error("Original snapshot missing: " + name)
                val current = contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Cannot read " + name)
                if (current != expected) error(name + " changed since the proposal. Generate a fresh proposal.")
            } else {
                if (projectTreeUri == null) error("New files require a selected project folder.")
                if (name.startsWith("/") || name.split("/").any { it == ".." || it.isBlank() }) error("Unsafe new file path: " + name)
            }
        }
    }

    private fun applyLocalFiles(approved: JSONObject) {
        val changes = approved.optJSONArray("changes") ?: JSONArray()
        val backups = linkedMapOf<ProjectFile, String>()
        val createdFiles = mutableListOf<ProjectFile>()
        try {
            for (i in 0 until changes.length()) {
                val change = changes.getJSONObject(i)
                val name = change.getString("path")
                val file = projectFiles[name]
                if (file != null) {
                    val expected = snapshotAtProposal[name] ?: error("Original snapshot missing: " + name)
                    val current = contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot read " + name)
                    if (current != expected) error(name + " changed since the proposal. Generate a fresh proposal.")
                    backups[file] = current
                } else {
                    if (projectTreeUri == null) error("New files require a selected project folder.")
                    if (name.startsWith("/") || name.split("/").any { it == ".." || it.isBlank() }) error("Unsafe new file path: " + name)
                }
            }
            for (i in 0 until changes.length()) {
                val change = changes.getJSONObject(i)
                val name = change.getString("path")
                val file = projectFiles[name] ?: createNewProjectFile(name).also {
                    createdFiles.add(it)
                    projectFiles[name] = it
                }
                contentResolver.openOutputStream(file.uri, "wt")?.bufferedWriter()?.use {
                    it.write(change.getString("proposed_content"))
                } ?: error("Cannot write " + file.name)
                file.source = change.getString("proposed_content")
            }
            request("POST", "/v1/agent/proposals/" + approved.optString("proposal_id") + "/applied", JSONObject()) { result, error ->
                proposal = result ?: approved
                if (error != null) toast("Files were written, but server status update failed: " + error)
                else toast("Changes applied successfully.")
                render()
            }
        } catch (e: Exception) {
            backups.forEach { (file, original) ->
                try { contentResolver.openOutputStream(file.uri, "wt")?.bufferedWriter()?.use { it.write(original) }; file.source = original } catch (_: Exception) {}
            }
            createdFiles.forEach { file ->
                try { DocumentFile.fromSingleUri(this, file.uri)?.delete() } catch (_: Exception) {}
                projectFiles.remove(file.name)
            }
            request("POST", "/v1/agent/proposals/" + approved.optString("proposal_id") + "/reject", JSONObject()) { rejected, _ ->
                if (rejected != null) proposal = rejected
                render()
            }
            toast("Apply stopped and rollback attempted: " + e.message)
        }
    }

    private fun rejectProposal() {
        val id = proposal?.optString("proposal_id") ?: return
        request("POST", "/v1/agent/proposals/" + id + "/reject", JSONObject()) { result, error ->
            if (error != null) toast("Couldn't reject: " + error)
            else { proposal = result; render(); toast("Proposal rejected.") }
        }
    }

    private fun openFolder() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 503)
    }

    private fun createNewProjectFile(path: String): ProjectFile {
        val rootDoc = DocumentFile.fromTreeUri(this, projectTreeUri!!) ?: error("Project folder is unavailable")
        val parts = path.split("/")
        var parent = rootDoc
        for (part in parts.dropLast(1)) {
            parent = parent.findFile(part) ?: parent.createDirectory(part) ?: error("Cannot create folder: " + part)
        }
        if (parent.findFile(parts.last()) != null) error("A file already exists at " + path + " but was not included in the selected source snapshot.")
        val created = parent.createFile("text/plain", parts.last()) ?: error("Cannot create " + path)
        return ProjectFile(path, created.uri, "")
    }

    private fun loadProjectFolder(uri: Uri) {
        executor.execute {
            val loaded = mutableListOf<ProjectFile>()
            var loadedBytes = 0
            var visitedNodes = 0
            val rootDoc = DocumentFile.fromTreeUri(this, uri)
            fun walk(folder: DocumentFile, prefix: String) {
                if (loaded.size >= 40 || loadedBytes >= 500_000 || visitedNodes >= 2000) return
                folder.listFiles().forEach { child ->
                    visitedNodes++
                    if (loaded.size >= 40 || loadedBytes >= 500_000 || visitedNodes >= 2000) return@forEach
                    val childName = child.name ?: return@forEach
                    if (child.isDirectory) {
                        if (childName !in setOf(".git", "node_modules", "build", ".gradle", ".venv", "venv", "__pycache__")) {
                            walk(child, prefix + childName + "/")
                        }
                    } else {
                        val name = childName
                        val ext = name.substringAfterLast(".", "").lowercase()
                        val allowed = setOf("py", "kt", "java", "js", "ts", "tsx", "jsx", "html", "css", "json", "xml", "md", "txt", "yml", "yaml", "toml", "gradle", "kts", "properties", "sh", "c", "h", "cpp", "cs", "lua", "rb", "go", "rs")
                        if (ext !in allowed || child.length() > 100_000L) return@forEach
                        try {
                            val bytes = contentResolver.openInputStream(child.uri)?.use { it.readBytes() } ?: return@forEach
                            if (bytes.size > 100_000 || loadedBytes + bytes.size > 500_000) return@forEach
                            val source = bytes.toString(Charsets.UTF_8)
                            loaded.add(ProjectFile(prefix + name, child.uri, source))
                            loadedBytes += bytes.size
                        } catch (_: Exception) {}
                    }
                }
            }
            try { if (rootDoc != null) walk(rootDoc, "") } catch (_: Exception) {}
            main.post {
                projectFiles.clear()
                var total = 0
                for (file in loaded) {
                    if (projectFiles.size >= 40 || total + file.source.toByteArray().size > 500_000) break
                    projectFiles[file.name] = file
                    total += file.source.toByteArray().size
                }
                render()
                toast("Loaded " + projectFiles.size + " source files from folder.")
            }
        }
    }

    private fun openFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, 501)
    }

    @Deprecated("Deprecated in Android API, retained for broad device compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 503 && resultCode == RESULT_OK && data?.data != null) {
            val uri = data.data!!
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
            projectTreeUri = uri
            getSharedPreferences("dexter", MODE_PRIVATE).edit().putString("project_tree_uri", uri.toString()).apply()
            loadProjectFolder(uri)
            return
        }
        if (requestCode == 502 && resultCode == RESULT_OK && data != null) {
            val spoken = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (spoken != null) composer?.append(spoken)
            return
        }
        if (requestCode != 501 || resultCode != RESULT_OK || data == null) return
        val uris = mutableListOf<Uri>()
        data.clipData?.let { clip -> for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri) }
        data.data?.let { if (uris.isEmpty()) uris.add(it) }
        uris.forEach { uri ->
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
        }
        executor.execute {
            val loaded = mutableListOf<ProjectFile>()
            for (uri in uris) {
                try {
                    val name = queryName(uri)
                    val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
                    if (bytes.size > 100_000) continue
                    val source = bytes.toString(Charsets.UTF_8)
                    loaded.add(ProjectFile(name, uri, source))
                } catch (_: Exception) {}
            }
            main.post {
                loaded.forEach { file ->
                    val total = projectFiles.values.sumOf { it.source.toByteArray().size }
                    if (projectFiles.size >= 40 || total + file.source.toByteArray().size > 500_000) toast("Skipped file due to project size limits: " + file.name)
                    else if (projectFiles.containsKey(file.name)) toast("Skipped duplicate filename: " + file.name)
                    else projectFiles[file.name] = file
                }
                render()
                toast("Added " + loaded.size + " file(s).")
            }
        }
    }

    private fun queryName(uri: Uri): String {
        var name = "source-" + (projectFiles.size + 1) + ".txt"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (cursor.moveToFirst() && index >= 0) name = cursor.getString(index)
        }
        return name.replace("/", "_").replace("\\\\", "_")
    }

    private fun startVoice() {
        try {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Dexter")
            }
            startActivityForResult(intent, 502)
        } catch (_: Exception) { toast("Voice input isn't available on this device.") }
    }

    private fun checkConnection(showResult: Boolean) {
        if (apiBase.isBlank()) { status.text = "● Set server"; status.setTextColor(muted); return }
        request("GET", "/health", null) { _, error ->
            if (error == null) {
                status.text = "● Connected"; status.setTextColor(green)
                if (showResult) toast("Dexter Core is connected.")
            } else {
                status.text = "● Offline"; status.setTextColor(0xFFFF8A80.toInt())
                if (showResult) toast(error)
            }
        }
    }

    private fun showSettings() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4)) }
        box.addView(label("Chat provider", 12f, muted))
        val choices = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val coreChoice = RadioButton(this).apply { text = "Dexter Core (Chat + Build tools)"; setTextColor(textColor); id = View.generateViewId() }
        val groqChoice = RadioButton(this).apply { text = "Groq cloud (direct Chat)"; setTextColor(textColor); id = View.generateViewId() }
        val localChoice = RadioButton(this).apply { text = "Local AI Edge Gallery (direct Chat)"; setTextColor(textColor); id = View.generateViewId() }
        choices.addView(coreChoice); choices.addView(groqChoice); choices.addView(localChoice)
        choices.check(when(aiProvider) { "groq" -> groqChoice.id; "local" -> localChoice.id; else -> coreChoice.id })
        val server = EditText(this).apply { setText(apiBase); hint = "Dexter Core URL"; setTextColor(textColor) }
        val token = EditText(this).apply { setText(apiToken); hint = "Dexter Core access token"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(textColor) }
        val providerBase = EditText(this).apply { setText(aiBase); hint = "Provider base URL"; setTextColor(textColor) }
        val model = EditText(this).apply { setText(aiModel); hint = "Model ID"; setTextColor(textColor) }
        val key = EditText(this).apply { hint = if (aiApiKey.isBlank()) "Groq API key (encrypted on device)" else "Key saved; enter to replace"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD; setTextColor(textColor) }
        box.addView(label("Dexter Core server (required for Build tools)", 12f, muted)); box.addView(server); box.addView(token)
        box.addView(label("Direct provider base URL", 12f, muted)); box.addView(providerBase)
        box.addView(label("Model ID", 12f, muted)); box.addView(model)
        box.addView(label("Groq API key (only required for Groq)", 12f, muted)); box.addView(key)
        AlertDialog.Builder(this).setTitle("Dexter AI settings")
            .setMessage("Direct Groq and Local modes currently power Chat only. Build tools still use Dexter Core. The Groq key is encrypted with Android Keystore.")
            .setView(ScrollView(this).apply { addView(box) })
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                apiBase = server.text.toString().trim().trimEnd('/')
                apiToken = token.text.toString().trim()
                val previousBase = aiBase
                val previousModel = aiModel
                aiProvider = when (choices.checkedRadioButtonId) { groqChoice.id -> "groq"; localChoice.id -> "local"; else -> "core" }
                aiBase = providerBase.text.toString().trim().trimEnd('/')
                aiModel = model.text.toString().trim()
                if (aiProvider == "local" && aiBase == "https://api.groq.com/openai/v1") {
                    aiBase = "http://127.0.0.1:8080/v1"
                    if (aiModel == "openai/gpt-oss-20b") aiModel = "Qwen2.5-1.5B-Instruct"
                } else if (aiProvider == "groq" && aiBase == "http://127.0.0.1:8080/v1") {
                    aiBase = "https://api.groq.com/openai/v1"
                    if (aiModel == "Qwen2.5-1.5B-Instruct") aiModel = "openai/gpt-oss-20b"
                }
                if (key.text.toString().isNotBlank()) aiApiKey = key.text.toString().trim()
                val encrypted = if (aiApiKey.isNotBlank()) encryptSecret(aiApiKey) else ""
                getSharedPreferences("dexter", MODE_PRIVATE).edit()
                    .putString("api_base", apiBase).putString("api_token", apiToken)
                    .putString("ai_provider", aiProvider).putString("ai_base", aiBase)
                    .putString("ai_model", aiModel).putString("ai_api_key", encrypted).apply()
                if (aiProvider == "core") checkConnection(true) else {
                    status.text = if (aiProvider == "groq" && aiApiKey.isBlank()) "● Add Groq key" else "● ${aiProvider.uppercase()} selected"
                    status.setTextColor(muted)
                    toast("Saved. Direct provider powers Chat; Build tools still need Dexter Core.")
                }
            }.show()
    }

    private fun requestProviderChat(message: String) {
        if (aiBase.isBlank() || aiModel.isBlank()) { addMessage("assistant", "Set provider URL and model in Settings."); render(); return }
        if (aiProvider == "groq" && aiApiKey.isBlank()) { addMessage("assistant", "Add your Groq API key in Settings."); render(); return }
        val payload = JSONObject().put("model", aiModel)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", message)))
            .put("temperature", 0.2).put("max_tokens", 2048)
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(aiBase.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 15000; readTimeout = 180000; doOutput = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    if (aiProvider == "groq") setRequestProperty("Authorization", "Bearer " + aiApiKey)
                    outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = BufferedReader(InputStreamReader(stream)).use { it.readText() }
                if (code !in 200..299) throw IllegalStateException(try { JSONObject(response).optJSONObject("error")?.optString("message") ?: response } catch (_: Exception) { response })
                val reply = JSONObject(response).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
                    ?: error("Provider returned no assistant message.")
                main.post { addMessage("assistant", reply); status.text = "● ${aiProvider.uppercase()} connected"; status.setTextColor(green); render() }
            } catch (e: Exception) {
                main.post { addMessage("assistant", "Provider error: " + (e.message ?: "Request failed")); render() }
            } finally { connection?.disconnect() }
        }
    }

    private fun encryptSecret(value: String): String {
        if (value.isBlank()) return ""
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "dexter_groq_api_key"
        val secret = if (store.containsAlias(alias)) store.getKey(alias, null) as SecretKey else {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
            generator.generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, secret)
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decryptSecret(stored: String): String {
        if (stored.isBlank()) return ""
        val parts = stored.split(":"); require(parts.size == 2)
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val secret = store.getKey("dexter_groq_api_key", null) as SecretKey
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    }

    private fun requireConnection(): Boolean {
        if (apiBase.isBlank()) { showSettings(); toast("Set the Dexter server address first."); return false }
        return true
    }

    private fun request(method: String, path: String, body: JSONObject?, done: (JSONObject?, String?) -> Unit) {
        if (apiBase.isBlank()) { done(null, "Server address not set"); return }
        executor.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(apiBase.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = method
                    connectTimeout = 12000
                    readTimeout = 120000
                    setRequestProperty("Accept", "application/json")
                    if (apiToken.isNotBlank()) setRequestProperty("Authorization", "Bearer " + apiToken)
                    if (body != null) {
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                        outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                    }
                }
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val response = BufferedReader(InputStreamReader(stream)).use { it.readText() }
                if (connection.responseCode !in 200..299) {
                    val detail = try { JSONObject(response).optString("detail", response) } catch (_: Exception) { response }
                    throw IllegalStateException(detail)
                }
                val parsed = if (response.isBlank()) JSONObject() else JSONObject(response)
                main.post { done(parsed, null) }
            } catch (e: Exception) {
                main.post { done(null, e.message ?: "Network error") }
            } finally { connection?.disconnect() }
        }
    }

    private fun addBubble(parent: LinearLayout, role: String, body: String) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = if (role == "user") Gravity.END else Gravity.START
            setPadding(0, dp(5), 0, dp(5))
        }
        val bubble = TextView(this).apply {
            text = body
            textSize = 15f
            setTextColor(textColor)
            setPadding(dp(13), dp(11), dp(13), dp(11))
            background = rounded(if (role == "user") 0xFF3B3B3B.toInt() else panel, 17)
        }
        wrapper.addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * .82f).toInt(), -2))
        parent.addView(wrapper)
    }

    private fun infoCard(title: String, body: String): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(11), dp(13), dp(11)); background = rounded(panel, 14)
        }
        card.addView(label(title, 14f, textColor, true))
        card.addView(label(body, 13f, muted))
        val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(8)
        card.layoutParams = lp
        return card
    }

    private fun codeBlock(body: String): View = TextView(this).apply {
        text = body
        textSize = 11f
        typeface = Typeface.MONOSPACE
        setTextColor(0xFFE0E0E0.toInt())
        setPadding(dp(12), dp(12), dp(12), dp(12))
        background = rounded(0xFF171717.toInt(), 10)
        val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(8); layoutParams = lp
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            text = value; textSize = size; setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(3), 0, dp(5))
        }

    private fun action(value: String, primary: Boolean, click: () -> Unit): TextView =
        TextView(this).apply {
            text = value; textSize = 13f; gravity = Gravity.CENTER
            setTextColor(if (primary) 0xFF202020.toInt() else textColor)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(if (primary) accent else panel2, 22)
            setOnClickListener { click() }
        }

    private fun space(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun rounded(color: Int, radius: Int) = android.graphics.drawable.GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radius).toFloat()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(value: String) = android.widget.Toast.makeText(this, value, android.widget.Toast.LENGTH_LONG).show()
}
