package com.otakustudios.dexter

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.ClipboardManager
import android.content.ClipData
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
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
    private var conversationId = ""
    private val savedConversations = mutableListOf<JSONObject>()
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
        projectTreeUri = prefs.getString("project_tree_uri", null)?.let { Uri.parse(it) }
        loadConversationHistory(prefs)
        startNewChat(saveCurrent = false, redraw = false)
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
        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brandMark = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        brand.addView(brandMark, LinearLayout.LayoutParams(dp(34), dp(34)))
        val brandName = TextView(this).apply {
            text = "Dexter"
            textSize = 21f
            setTextColor(textColor)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(9), 0, 0, 0)
        }
        brand.addView(brandName)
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
        // Keep the newest message visible after initial load and every chat redraw.
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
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
        content.addView(label("Describe the project or feature. Choose a folder in Files; an empty folder can be built from scratch.", 13f, muted))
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
        content.addView(action("Run 5-specialist engineering review", false) { runTeamReview() })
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
            list.addView(if (projectTreeUri != null) infoCard("Empty project folder", "This folder is ready. Switch to Build and describe the project; Dexter can create its folders and files here.") else infoCard("No project selected", "Choose a project folder to inspect or edit an existing project, or start a new one in an empty folder."))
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
            startNewChat()
            true
        }
        menu.menu.add("Chat history").setOnMenuItemClickListener {
            showChatHistory()
            true
        }
        menu.menu.add("Tone  •  Friend / Polished").setOnMenuItemClickListener { showToneSettings(); true }
        menu.menu.add("Start History lesson").setOnMenuItemClickListener {
            tab = "Chat"
            render()
            composer?.setText("Teach me WBBSE Class 10 History from the beginning. First check which chapter and textbook I'm using if the syllabus is uncertain. Explain it like a story in simple language, then give a short timeline, exam-important points, and quiz me one question at a time.")
            composer?.setSelection(composer?.text?.length ?: 0)
            true
        }
        menu.menu.add("Debug my code").setOnMenuItemClickListener {
            tab = "Chat"
            render()
            composer?.setText("Help me debug this. First identify my device, operating system, language, and runtime from the details I provide. Ask for the exact error and relevant code if missing. Explain the cause, then give the smallest complete reliable fix. Don't assume desktop Python tools work on Android or QPython.")
            composer?.setSelection(composer?.text?.length ?: 0)
            true
        }
        menu.menu.add("Server settings").setOnMenuItemClickListener { showSettings(); true }
        menu.show()
    }

    private fun showToneSettings() {
        val prefs = getSharedPreferences("dexter", MODE_PRIVATE)
        val isPolished = prefs.getString("chat_tone", "everyday") == "polished"

        val modeLabel = TextView(this).apply {
            text = if (isPolished) "Polished mode • clean language" else "Friend mode • relaxed, natural banter"
            textSize = 13f
            setTextColor(muted)
            setPadding(dp(14), dp(2), dp(14), dp(12))
        }
        val toneSwitch = Switch(this).apply {
            isChecked = isPolished
            text = "Polished tone"
            textSize = 15f
            setTextColor(textColor)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val switchRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(panel2, 14)
            addView(toneSwitch, LinearLayout.LayoutParams(-1, -2))
            addView(modeLabel)
        }
        toneSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putString("chat_tone", if (checked) "polished" else "everyday").apply()
            modeLabel.text = if (checked) {
                "Polished mode • clean language, no swearing"
            } else {
                "Friend mode • slang, jokes and occasional swearing"
            }
            toast(if (checked) "Polished mode ON" else "Friend mode ON")
        }
        switchRow.setOnClickListener { toneSwitch.isChecked = !toneSwitch.isChecked }

        AlertDialog.Builder(this)
            .setTitle("Dexter's tone")
            .setMessage("Choose how Dexter talks. This setting stays saved.")
            .setView(switchRow)
            .setPositiveButton("Done", null)
            .show()
    }

    private fun sendChat() {
        val message = composer?.text?.toString()?.trim().orEmpty()
        if (message.isBlank()) return
        addMessage("user", message)
        composer?.setText("")
        render()
        if (!requireConnection()) return
        val tone = getSharedPreferences("dexter", MODE_PRIVATE).getString("chat_tone", "everyday") ?: "everyday"
        val body = JSONObject().put("message", message).put("tone", tone)
        if (conversationId.isNotBlank()) body.put("conversation_id", conversationId)
        request("POST", "/v1/chat", body) { result, error ->
            if (error != null) addMessage("assistant", "I couldn't reach the server: " + error)
            else {
                conversationId = result!!.optString("conversation_id", conversationId)
                addMessage("assistant", result.optString("reply"))
                status.text = "● Connected"
                status.setTextColor(green)
            }
            render()
        }
    }

    private fun addMessage(role: String, body: String) {
        messages.add(role to body)
        val arr = JSONArray()
        messages.takeLast(100).forEach { arr.put(JSONObject().put("role", it.first).put("content", it.second)) }
        saveCurrentConversation()
    }

    private fun loadConversationHistory(prefs: android.content.SharedPreferences) {
        savedConversations.clear()
        try {
            val stored = prefs.getString("conversations", null)
            if (stored != null) {
                val array = JSONArray(stored)
                for (i in 0 until array.length()) savedConversations.add(array.getJSONObject(i))
            } else {
                // One-time migration from the old single-chat storage format.
                val legacy = prefs.getString("messages", null)
                if (!legacy.isNullOrBlank()) {
                    val oldMessages = JSONArray(legacy)
                    if (oldMessages.length() > 0) {
                        val old = JSONObject()
                            .put("id", prefs.getString("conversation_id", "") ?: "")
                            .put("title", "Previous conversation")
                            .put("updated", System.currentTimeMillis())
                            .put("messages", oldMessages)
                        savedConversations.add(old)
                    }
                }
                // Persist the migrated list immediately so the legacy transcript is
                // not dependent on the user sending another message first.
                prefs.edit()
                    .putString("conversations", JSONArray(savedConversations).toString())
                    .apply()
            }
        } catch (_: Exception) { savedConversations.clear() }
    }

    private fun saveCurrentConversation() {
        if (messages.isEmpty()) return
        val array = JSONArray()
        messages.takeLast(100).forEach { (role, body) ->
            array.put(JSONObject().put("role", role).put("content", body))
        }
        val firstUser = messages.firstOrNull { it.first == "user" }?.second.orEmpty()
        val title = firstUser.replace("\\n", " ").trim().let {
            if (it.length > 48) it.take(48).trimEnd() + "…" else it
        }.ifBlank { "New conversation" }
        val record = JSONObject()
            .put("id", conversationId)
            .put("title", title)
            .put("updated", System.currentTimeMillis())
            .put("messages", array)
        val existing = savedConversations.indexOfFirst { it.optString("id") == conversationId }
        if (existing >= 0) savedConversations[existing] = record else savedConversations.add(record)
        savedConversations.sortByDescending { it.optLong("updated") }
        while (savedConversations.size > 100) savedConversations.removeAt(savedConversations.lastIndex)
        getSharedPreferences("dexter", MODE_PRIVATE).edit()
            .putString("conversations", JSONArray(savedConversations).toString())
            .apply()
    }

    private fun startNewChat(saveCurrent: Boolean = true, redraw: Boolean = true) {
        if (saveCurrent) saveCurrentConversation()
        messages.clear()
        conversationId = UUID.randomUUID().toString()
        if (redraw) render()
    }

    private fun openSavedConversation(index: Int) {
        val record = savedConversations.getOrNull(index) ?: return
        messages.clear()
        val array = record.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            messages.add(item.optString("role") to item.optString("content"))
        }
        conversationId = record.optString("id").ifBlank { UUID.randomUUID().toString() }
        render()
    }

    private fun showChatHistory() {
        saveCurrentConversation()
        if (savedConversations.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Chat history")
                .setMessage("Your previous conversations will appear here.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = savedConversations.map { record ->
            val title = record.optString("title", "Conversation")
            val preview = record.optJSONArray("messages")?.let { arr ->
                if (arr.length() > 0) arr.optJSONObject(arr.length() - 1)?.optString("content").orEmpty() else ""
            }.orEmpty().replace("\\n", " ")
            title + if (preview.isNotBlank()) "\\n" + preview.take(72) else ""
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Chat history")
            .setItems(labels) { _, which -> openSavedConversation(which) }
            .setPositiveButton("Close", null).show()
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
        if (projectFiles.isEmpty() && projectTreeUri == null) { toast("Choose a project folder first. An empty folder is fine for a new project."); return }
        if (projectFiles.size > 100 || projectFiles.values.sumOf { it.source.toByteArray().size } > 1_000_000) {
            toast("Keep the project snapshot under 100 files and 1 MB. Build larger projects in focused stages."); return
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
                if (loaded.size >= 100 || loadedBytes >= 1_000_000 || visitedNodes >= 5000) return
                folder.listFiles().forEach { child ->
                    visitedNodes++
                    if (loaded.size >= 100 || loadedBytes >= 1_000_000 || visitedNodes >= 5000) return@forEach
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
                            if (bytes.size > 100_000 || loadedBytes + bytes.size > 1_000_000) return@forEach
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
                    if (projectFiles.size >= 100 || total + file.source.toByteArray().size > 1_000_000) break
                    projectFiles[file.name] = file
                    total += file.source.toByteArray().size
                }
                render()
                toast("Loaded " + projectFiles.size + " source files (limit: 100 files / 1 MB).")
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
                    if (projectFiles.size >= 100 || total + file.source.toByteArray().size > 1_000_000) toast("Skipped file due to project size limits: " + file.name)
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
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        val input = EditText(this).apply {
            setText(apiBase); hint = "https://your-dexter-server"
            setTextColor(textColor); setHintTextColor(muted)
        }
        val token = EditText(this).apply {
            setText(apiToken); hint = "Access token (if enabled on server)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(textColor); setHintTextColor(muted)
        }
        box.addView(label("Server address", 12f, muted))
        box.addView(input)
        box.addView(label("Server access token", 12f, muted))
        box.addView(token)
        fun saveAndTest() {
            apiBase = input.text.toString().trim().trimEnd('/')
            apiToken = token.text.toString().trim()
            getSharedPreferences("dexter", MODE_PRIVATE).edit()
                .putString("api_base", apiBase).putString("api_token", apiToken).apply()
            checkConnection(true)
        }
        AlertDialog.Builder(this).setTitle("Dexter server")
            .setMessage("The AI provider key stays on the server. Enter only the optional Dexter access token here.")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Test") { _, _ -> saveAndTest() }
            .setPositiveButton("Save") { _, _ -> saveAndTest() }.show()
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
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(13), dp(9), dp(13), dp(9))
            background = rounded(if (role == "user") 0xFF3B3B3B.toInt() else panel, 17)
        }
        renderFormattedMessage(bubble, body)
        val copy = TextView(this).apply {
            text = "Copy reply"
            textSize = 11f
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setTextColor(muted)
            setPadding(dp(8), dp(7), 0, dp(2))
            setOnClickListener {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Dexter message", body))
                toast("Message copied.")
            }
        }
        bubble.addView(copy, LinearLayout.LayoutParams(-1, -2))
        wrapper.addView(bubble, LinearLayout.LayoutParams((resources.displayMetrics.widthPixels * .86f).toInt(), -2))
        parent.addView(wrapper)
    }

    private fun renderFormattedMessage(parent: LinearLayout, body: String) {
        val fence = Regex("${"```"}([A-Za-z0-9_+.#-]*)[ \\t]*\\n([\\s\\S]*?)${"```"}")
        var cursor = 0
        fence.findAll(body).forEach { match ->
            if (match.range.first > cursor) addMarkdownText(parent, body.substring(cursor, match.range.first))
            val language = match.groupValues[1].ifBlank { "CODE" }.uppercase(Locale.ROOT)
            parent.addView(codeBlock(match.groupValues[2].trimEnd(), language))
            cursor = match.range.last + 1
        }
        if (cursor < body.length) addMarkdownText(parent, body.substring(cursor))
        if (body.isBlank()) addMarkdownText(parent, body)
    }

    private fun addMarkdownText(parent: LinearLayout, source: String) {
        source.replace("\r\n", "\n").split("\n").forEach { raw ->
            val line = raw.trimEnd()
            if (line.isBlank()) {
                parent.addView(space(5))
                return@forEach
            }
            val heading = Regex("^(#{1,3})\\s+(.+)$").find(line)
            val bullet = Regex("^\\s*[-*•]\\s+(.+)$").find(line)
            val numbered = Regex("^\\s*(\\d+)[.)]\\s+(.+)$").find(line)
            val quote = Regex("^>\\s?(.*)$").find(line)
            val value: String
            val size: Float
            val bold: Boolean
            when {
                heading != null -> {
                    value = heading.groupValues[2]
                    size = when (heading.groupValues[1].length) { 1 -> 18f; 2 -> 16f; else -> 15f }
                    bold = true
                }
                bullet != null -> { value = "•  " + bullet.groupValues[1]; size = 14f; bold = false }
                numbered != null -> { value = numbered.groupValues[1] + ".  " + numbered.groupValues[2]; size = 14f; bold = false }
                quote != null -> { value = "“" + quote.groupValues[1] + "”"; size = 14f; bold = false }
                else -> { value = line; size = 14.5f; bold = false }
            }
            val view = TextView(this).apply {
                text = styledInline(value)
                textSize = size
                setTextColor(if (quote != null) muted else textColor)
                if (bold) typeface = Typeface.DEFAULT_BOLD
                setTextIsSelectable(true)
                setPadding(0, dp(2), 0, dp(if (heading != null) 5 else 3))
            }
            parent.addView(view, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun styledInline(source: String): CharSequence {
        val result = SpannableStringBuilder()
        val tick = "${"`"}"
        val token = Regex("(\\*\\*.+?\\*\\*|\\*[^*]+\\*|" + tick + "[^" + tick + "]+" + tick + ")")
        var cursor = 0
        token.findAll(source).forEach { match ->
            result.append(source.substring(cursor, match.range.first))
            val raw = match.value
            val content = when {
                raw.startsWith("**") -> raw.substring(2, raw.length - 2)
                raw.startsWith("*") -> raw.substring(1, raw.length - 1)
                else -> raw.substring(1, raw.length - 1)
            }
            val start = result.length
            result.append(content)
            val end = result.length
            when {
                raw.startsWith("**") -> result.setSpan(StyleSpan(Typeface.BOLD), start, end, 0)
                raw.startsWith("*") -> result.setSpan(StyleSpan(Typeface.ITALIC), start, end, 0)
                else -> {
                    result.setSpan(TypefaceSpan("monospace"), start, end, 0)
                    result.setSpan(BackgroundColorSpan(0xFF171717.toInt()), start, end, 0)
                    result.setSpan(ForegroundColorSpan(0xFFFFD180.toInt()), start, end, 0)
                }
            }
            cursor = match.range.last + 1
        }
        result.append(source.substring(cursor))
        return result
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

    private fun codeBlock(body: String, language: String = "CODE"): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = rounded(0xFF171717.toInt(), 10)
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(label(language, 11f, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(action("Copy code", true) {
            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Dexter code", body))
            toast("Code copied. Paste it wherever you need.")
        })
        card.addView(header)
        val source = TextView(this).apply {
            text = body
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(0xFFE0E0E0.toInt())
            setPadding(dp(4), dp(10), dp(4), dp(4))
            setTextIsSelectable(true)
        }
        card.addView(source)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = dp(8)
        card.layoutParams = lp
        return card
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
