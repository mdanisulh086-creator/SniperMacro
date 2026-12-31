package com.snipermacro.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Bg = Color(0xFF090A0C)
private val Panel = Color(0xFF141619)
private val Panel2 = Color(0xFF1B1D21)
private val Red = Color(0xFFE53945)
private val White = Color(0xFFF4F5F6)
private val Muted = Color(0xFF8B9098)

private data class Step(val title: String, val delayMs: Int = 100)
private data class Macro(val id: String = UUID.randomUUID().toString(), val name: String, val steps: List<Step>, val repeat: Int = 1, val delayMs: Int = 100)
private enum class Page { DASHBOARD, EDITOR, LIBRARY }

private class MacroStore(context: Context) {
    private val prefs = context.getSharedPreferences("sniper_macro_local", Context.MODE_PRIVATE)
    fun load(): List<Macro> = try {
        val arr = JSONArray(prefs.getString("macros", "[]") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val stepsJson = o.optJSONArray("steps") ?: JSONArray()
            Macro(o.optString("id", UUID.randomUUID().toString()), o.optString("name", "Untitled macro"),
                (0 until stepsJson.length()).map { j -> val s = stepsJson.getJSONObject(j); Step(s.optString("title", "Action"), s.optInt("delayMs", 100)) },
                o.optInt("repeat", 1).coerceIn(1, 99), o.optInt("delayMs", 100).coerceIn(0, 60000))
        }
    } catch (_: Exception) { emptyList() }
    fun save(macros: List<Macro>) { prefs.edit().putString("macros", encode(macros)).apply() }
    fun encode(macros: List<Macro>): String = JSONArray().apply {
        macros.forEach { m -> put(JSONObject().put("id", m.id).put("name", m.name).put("repeat", m.repeat).put("delayMs", m.delayMs).put("steps", JSONArray().apply { m.steps.forEach { put(JSONObject().put("title", it.title).put("delayMs", it.delayMs)) } })) }
    }.toString(2)
    fun decode(text: String): List<Macro> {
        val arr = JSONArray(text)
        require(arr.length() <= 500) { "This file contains too many macros." }
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i); val steps = o.optJSONArray("steps") ?: JSONArray()
            require(steps.length() <= 200) { "A macro contains too many steps." }
            Macro(o.optString("id").ifBlank { UUID.randomUUID().toString() }, o.optString("name").ifBlank { "Imported macro" },
                (0 until steps.length()).map { j -> val s = steps.getJSONObject(j); Step(s.optString("title", "Action"), s.optInt("delayMs", 100).coerceIn(0, 60000)) },
                o.optInt("repeat", 1).coerceIn(1, 99), o.optInt("delayMs", 100).coerceIn(0, 60000))
        }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(9, 10, 12)
        window.navigationBarColor = android.graphics.Color.rgb(9, 10, 12)
        setContent { SniperApp() }
    }
}

@Composable
private fun SniperApp() {
    val context = LocalContext.current
    val store = remember { MacroStore(context) }
    var macros by remember { mutableStateOf(store.load()) }
    var page by remember { mutableStateOf(Page.DASHBOARD) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var draftName by remember { mutableStateOf("") }
    var draftSteps by remember { mutableStateOf(listOf(Step("Press", 100), Step("Release", 100))) }
    var repeatCount by remember { mutableIntStateOf(1) }
    var macroDelay by remember { mutableIntStateOf(100) }
    var notice by remember { mutableStateOf<String?>(null) }
    var showDelete by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) try { context.contentResolver.openOutputStream(uri)?.use { it.write(store.encode(macros).toByteArray(Charsets.UTF_8)) }; notice = "Macro configuration exported" } catch (e: Exception) { notice = "Export failed: ${e.message ?: "could not write file"}" }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try { val raw = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: error("Could not read file"); require(raw.length <= 2_000_000) { "The configuration file is too large." }; val imported = store.decode(raw); macros = (macros + imported).distinctBy { it.id }; store.save(macros); notice = "Imported ${imported.size} macro${if (imported.size == 1) "" else "s"}" } catch (e: Exception) { notice = "Import failed: ${e.message ?: "invalid file"}" }
    }
    fun openEditor(m: Macro?) {
        editingId = m?.id; draftName = m?.name ?: ""; draftSteps = m?.steps?.toList() ?: listOf(Step("Press", 100), Step("Release", 100)); repeatCount = m?.repeat ?: 1; macroDelay = m?.delayMs ?: 100; page = Page.EDITOR
    }
    BackHandler(enabled = page != Page.DASHBOARD) { page = Page.DASHBOARD }
    fun persist() {
        val cleanName = draftName.trim()
        if (cleanName.isEmpty()) { notice = "Enter a macro name"; return }
        if (draftSteps.isEmpty()) { notice = "Add at least one sequence step"; return }
        val result = Macro(editingId ?: UUID.randomUUID().toString(), cleanName, draftSteps, repeatCount.coerceIn(1, 99), macroDelay.coerceIn(0, 60000))
        macros = (if (editingId == null) macros + result else macros.map { if (it.id == editingId) result else it })
        store.save(macros); page = Page.DASHBOARD; notice = "Macro saved"
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Bg, surface = Panel, onBackground = White, onSurface = White)) {
        Scaffold(containerColor = Bg, snackbarHost = { SnackbarHost(remember { SnackbarHostState() }.also { host -> LaunchedEffect(notice) { notice?.let { host.showSnackbar(it); notice = null } } }) }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                Header(page, onBack = { page = if (page == Page.EDITOR) Page.DASHBOARD else Page.DASHBOARD }, onLibrary = { page = Page.LIBRARY })
                AnimatedContent(page, label = "page") { active ->
                    when (active) {
                        Page.DASHBOARD -> Dashboard(macros, onCreate = { openEditor(null) }, onEdit = { openEditor(it) }, onDelete = { showDelete = it }, onLibrary = { page = Page.LIBRARY })
                        Page.EDITOR -> Editor(draftName, { draftName = it }, draftSteps, { draftSteps = it }, repeatCount, { repeatCount = it }, macroDelay, { macroDelay = it }, onSave = ::persist, onCancel = { page = Page.DASHBOARD })
                        Page.LIBRARY -> Library(macros, onEdit = { openEditor(it) }, onDelete = { showDelete = it }, onBack = { page = Page.DASHBOARD }, onImport = { importLauncher.launch(arrayOf("application/json", "text/*", "*/*")) }, onExport = { exportLauncher.launch("sniper-macros.json") })
                    }
                }
            }
        }
    }
    showDelete?.let { id ->
        val selected = macros.find { it.id == id }
        AlertDialog(onDismissRequest = { showDelete = null }, title = { Text("Delete macro?") }, text = { Text("${selected?.name ?: "This macro"} will be removed from this device.") }, confirmButton = { TextButton(onClick = { macros = macros.filterNot { it.id == id }; store.save(macros); showDelete = null; notice = "Macro deleted" }) { Text("Delete", color = Red) } }, dismissButton = { TextButton(onClick = { showDelete = null }) { Text("Cancel") } }, containerColor = Panel)
    }
}

@Composable
private fun Header(page: Page, onBack: () -> Unit, onLibrary: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Bg).padding(horizontal = 20.dp, vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
        if (page != Page.DASHBOARD) IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) { Icon(Icons.Default.ArrowBack, "Back", tint = White) }
        Box(Modifier.size(36.dp).background(Red, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Text("S", color = White, fontWeight = FontWeight.Black, fontSize = 21.sp) }
        Spacer(Modifier.width(11.dp)); Column(Modifier.weight(1f)) { Text("SNIPER MACRO", fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp, fontSize = 15.sp); Text("OFFLINE MACRO STUDIO", color = Muted, fontSize = 9.sp, letterSpacing = 1.7.sp) }
        if (page == Page.DASHBOARD) IconButton(onClick = onLibrary) { Icon(Icons.Default.FolderOpen, "Open macro library", tint = White) }
    }
}

@Composable
private fun Dashboard(macros: List<Macro>, onCreate: () -> Unit, onEdit: (Macro) -> Unit, onDelete: (String) -> Unit, onLibrary: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) { Text("CONTROL CENTER", color = Red, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.weight(1f)); Box(Modifier.background(Color(0xFF17251D), CircleShape).padding(horizontal = 9.dp, vertical = 5.dp)) { Text("●  OFFLINE", color = Color(0xFF74D99A), fontSize = 9.sp, fontWeight = FontWeight.Bold) } }
                Spacer(Modifier.height(17.dp)); Text("Build your\nsequence.", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold); Spacer(Modifier.height(9.dp)); Text("Design and organize macro configurations on this device.", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(20.dp)); Button(onClick = onCreate, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("CREATE NEW MACRO", fontWeight = FontWeight.Bold, letterSpacing = .7.sp) }
            }
        }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("PUSH BUTTON DEMO", color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = .7.sp); Spacer(Modifier.weight(1f)); Text("PRESS + HOLD", color = Muted, fontSize = 10.sp) } }
        item { PushDemo() }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("YOUR MACROS", color = White, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = .7.sp); Spacer(Modifier.weight(1f)); Text("${macros.size} SAVED", color = Muted, fontSize = 10.sp) } }
        if (macros.isEmpty()) item { EmptyState("Your library is clear", "Create a macro to start building a sequence.", onCreate) }
        items(macros.take(5), key = { it.id }) { m -> MacroCard(m, { onEdit(m) }, { onDelete(m.id) }) }
        if (macros.size > 5) item { OutlinedButton(onClick = onLibrary, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) { Text("VIEW ALL ${macros.size} MACROS") } }
        item { Text("Configuration and button demonstration only · No automated input", Modifier.fillMaxWidth(), color = Muted, fontSize = 10.sp) }
    }
}

@Composable
private fun PushDemo() {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) .96f else 1f, label = "push")
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(86.dp).scale(scale).background(if (pressed) Color(0xFF9F2630) else Red, RoundedCornerShape(15.dp)).border(1.dp, if (pressed) Color(0xFFFF7981) else Color(0xFFFF5964), RoundedCornerShape(15.dp)).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                try { waitForUpOrCancellation() } finally { pressed = false }
            }
        }, contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.PlayArrow, null, tint = White, modifier = Modifier.size(27.dp)); Text(if (pressed) "PRESSED" else "PRESS & HOLD", color = White, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 1.3.sp) }
        }
        Spacer(Modifier.height(12.dp)); Row(verticalAlignment = Alignment.CenterVertically) { StateDot(pressed, "PRESS"); Spacer(Modifier.width(26.dp)); StateDot(!pressed, "RELEASE") }
        Spacer(Modifier.height(8.dp)); Text("Finger up or touch canceled = immediate release", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun StateDot(active: Boolean, label: String) { Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.size(7.dp).background(if (active) Red else Color(0xFF454950), CircleShape)); Spacer(Modifier.width(6.dp)); Text(label, color = if (active) White else Muted, fontSize = 9.sp, letterSpacing = .8.sp, fontWeight = FontWeight.Bold) } }

private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.waitForUpOrCancellation(): androidx.compose.ui.input.pointer.PointerInputChange? {
    var released: androidx.compose.ui.input.pointer.PointerInputChange? = null
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull() ?: return@awaitPointerEventScope
            if (change.changedToUp()) { released = change; return@awaitPointerEventScope }
            if (event.changes.any { it.isConsumed || !it.pressed }) return@awaitPointerEventScope
        }
    }
    return released
}

@Composable
private fun Editor(name: String, onName: (String) -> Unit, steps: List<Step>, onSteps: (List<Step>) -> Unit, repeat: Int, onRepeat: (Int) -> Unit, delay: Int, onDelay: (Int) -> Unit, onSave: () -> Unit, onCancel: () -> Unit) {
    LazyColumn(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Text("MACRO EDITOR", color = Red, letterSpacing = 2.sp, fontSize = 10.sp, fontWeight = FontWeight.Bold); Text("Configure sequence", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold); Text("A local preset for demonstration and organization.", color = Muted, fontSize = 12.sp) }
        item { SectionCard("IDENTITY") { OutlinedTextField(value = name, onValueChange = onName, label = { Text("Macro name") }, placeholder = { Text("e.g. Quick sequence") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = fieldColors()) } }
        item { SectionCard("SEQUENCE STEPS") {
            steps.forEachIndexed { index, step ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(Panel2, RoundedCornerShape(11.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).background(Color(0xFF332024), CircleShape), contentAlignment = Alignment.Center) { Text("${index + 1}", color = Red, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text(step.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Text("Configuration step", color = Muted, fontSize = 10.sp) }
                    IconButton(onClick = { onSteps(steps.mapIndexed { i, s -> if (i == index) s.copy(delayMs = (s.delayMs - 10).coerceAtLeast(0)) else s }) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Remove, "Decrease ${step.title} delay", tint = Muted, modifier = Modifier.size(16.dp)) }
                    Text("${step.delayMs}", color = White, fontSize = 10.sp, fontWeight = FontWeight.Bold); Text("ms", color = Muted, fontSize = 9.sp)
                    IconButton(onClick = { onSteps(steps.mapIndexed { i, s -> if (i == index) s.copy(delayMs = (s.delayMs + 10).coerceAtMost(60000)) else s }) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Add, "Increase ${step.title} delay", tint = Red, modifier = Modifier.size(16.dp)) }
                    IconButton(onClick = { if (steps.size > 1) onSteps(steps.filterIndexed { i, _ -> i != index }) }, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Delete, "Remove ${step.title}", tint = if (steps.size > 1) Color(0xFFCA6269) else Color(0xFF41444A), modifier = Modifier.size(16.dp)) }
                }
            }
            Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = { onSteps(steps + Step("Step ${steps.size + 1}", delay)) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(11.dp), border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF393C42))) { Icon(Icons.Default.Add, null, tint = Red); Spacer(Modifier.width(5.dp)); Text("ADD STEP", color = White, fontWeight = FontWeight.Bold, fontSize = 11.sp) }
        } }
        item { SectionCard("TIMING & REPEAT") {
            NumberSetting("Default delay", "$delay ms", { onDelay((delay + it).coerceIn(0, 60000)) }, "Each tap changes delay by 10 ms", 10)
            HorizontalDivider(color = Color(0xFF292C31))
            NumberSetting("Repeat count", "$repeat×", { onRepeat((repeat + it).coerceIn(1, 99)) }, "1–99 passes")
        } }
        item { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(12.dp)) { Text("CANCEL") }; Button(onClick = onSave, modifier = Modifier.weight(1.5f).height(50.dp), shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Icon(Icons.Default.Save, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(7.dp)); Text("SAVE MACRO", fontWeight = FontWeight.Bold) } } }
        item { Text("These settings describe a sequence only. They do not control other apps.", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(bottom = 20.dp)) }
    }
}

@Composable
private fun NumberSetting(label: String, value: String, onChange: (Int) -> Unit, hint: String, step: Int = 1) { Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp); Text(hint, color = Muted, fontSize = 10.sp) }; IconButton(onClick = { onChange(-step) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Remove, "Decrease $label", tint = Muted) }; Text(value, color = White, modifier = Modifier.widthIn(min = 48.dp), fontWeight = FontWeight.Bold); IconButton(onClick = { onChange(step) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Add, "Increase $label", tint = Red) } } }

@Composable
private fun Library(macros: List<Macro>, onEdit: (Macro) -> Unit, onDelete: (String) -> Unit, onBack: () -> Unit, onImport: () -> Unit, onExport: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.padding(top = 7.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("MACRO LIBRARY", color = Red, letterSpacing = 2.sp, fontSize = 10.sp, fontWeight = FontWeight.Bold); Text("Your configurations", fontSize = 26.sp, fontWeight = FontWeight.ExtraBold) }; IconButton(onClick = onImport) { Icon(Icons.Default.FileDownload, "Import configuration", tint = White) }; IconButton(onClick = onExport) { Icon(Icons.Default.FileUpload, "Export configurations", tint = Red) } }
        Text("Stored on this device · JSON configuration files", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 13.dp))
        if (macros.isEmpty()) EmptyState("No macros saved", "Create a macro or import a configuration file.", onBack)
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(bottom = 24.dp)) { items(macros, key = { it.id }) { MacroCard(it, { onEdit(it) }, { onDelete(it.id) }) } }
    }
}

@Composable
private fun MacroCard(m: Macro, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(15.dp)).clickable(onClick = onEdit).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(Color(0xFF332024), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Tune, null, tint = Red, modifier = Modifier.size(20.dp)) }
        Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(m.name, fontWeight = FontWeight.Bold, fontSize = 14.sp); Spacer(Modifier.height(3.dp)); Text("${m.steps.size} steps  ·  ${m.repeat}× repeat  ·  ${m.delayMs} ms delay", color = Muted, fontSize = 10.sp) }
        IconButton(onClick = onEdit, modifier = Modifier.size(35.dp)) { Icon(Icons.Default.Edit, "Edit ${m.name}", tint = Muted, modifier = Modifier.size(17.dp)) }; IconButton(onClick = onDelete, modifier = Modifier.size(35.dp)) { Icon(Icons.Default.Delete, "Delete ${m.name}", tint = Color(0xFFCA6269), modifier = Modifier.size(17.dp)) }
    }
}

@Composable
private fun EmptyState(title: String, text: String, action: () -> Unit) { Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(44.dp).background(Panel2, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.FolderOpen, null, tint = Muted) }; Spacer(Modifier.height(12.dp)); Text(title, fontWeight = FontWeight.Bold); Spacer(Modifier.height(4.dp)); Text(text, color = Muted, fontSize = 11.sp); Spacer(Modifier.height(13.dp)); TextButton(onClick = action) { Text("GET STARTED", color = Red, fontWeight = FontWeight.Bold) } } }

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) { Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp)).padding(14.dp)) { Text(title, color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(10.dp)); content() } }

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(focusedBorderColor = Red, unfocusedBorderColor = Color(0xFF3A3D43), focusedLabelColor = Red, unfocusedLabelColor = Muted, cursorColor = Red, focusedTextColor = White, unfocusedTextColor = White)
