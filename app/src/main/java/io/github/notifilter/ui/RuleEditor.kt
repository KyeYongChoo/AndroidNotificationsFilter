package io.github.notifilter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.notifilter.AppLabels
import io.github.notifilter.NotificationInfo
import io.github.notifilter.Rule
import io.github.notifilter.Store
import io.github.notifilter.excerpt
import io.github.notifilter.joinKeywords
import io.github.notifilter.keywordErrors
import io.github.notifilter.splitKeywords
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

private const val PREVIEW_LIMIT = 20

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuleEditor(
    initial: Rule,
    isNew: Boolean,
    source: NotificationInfo?,
    onSave: (Rule) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var packageName by rememberSaveable { mutableStateOf(initial.packageName) }
    var titleKeywords by rememberSaveable { mutableStateOf(splitKeywords(initial.titlePattern)) }
    var textKeywords by rememberSaveable { mutableStateOf(splitKeywords(initial.textPattern)) }
    var ignoreCase by rememberSaveable { mutableStateOf(initial.ignoreCase) }
    var enabled by rememberSaveable { mutableStateOf(initial.enabled) }
    var pickingApp by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var showGuide by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()

    // Takes over the screen; what's been typed so far is kept above.
    if (showGuide) {
        BackHandler { showGuide = false }
        PatternGuide(onBack = { showGuide = false })
        return
    }

    val candidate = initial.copy(
        packageName = packageName.trim(),
        titlePattern = remember(titleKeywords) { joinKeywords(titleKeywords) },
        textPattern = remember(textKeywords) { joinKeywords(textKeywords) },
        ignoreCase = ignoreCase,
        enabled = enabled,
    )
    val titleErrors = remember(titleKeywords, ignoreCase) { keywordErrors(titleKeywords, ignoreCase) }
    val textErrors = remember(textKeywords, ignoreCase) { keywordErrors(textKeywords, ignoreCase) }
    val canSave = !candidate.isEmpty && (titleErrors + textErrors).all { it == null }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "New rule" else "Edit rule") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (!isNew) {
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete rule") }
                    }
                    TextButton(
                        onClick = { onSave(candidate) },
                        enabled = canSave,
                        modifier = Modifier.tourTarget(TourTarget.SaveRule),
                    ) { Text("Save") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isNew) Instructions(initial)
            OutlinedTextField(
                value = packageName,
                onValueChange = { packageName = it },
                label = { Text("App") },
                placeholder = { Text("Any app") },
                singleLine = true,
                supportingText = {
                    val pkg = packageName.trim()
                    Text(if (pkg.isEmpty()) "Which app it comes from. Leave empty for any app." else AppLabels.get(context, pkg) ?: "Package name")
                },
                trailingIcon = {
                    IconButton(onClick = { pickingApp = true }) { Icon(Icons.Default.ArrowDropDown, "Choose app") }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            KeywordFields("Keywords in title", titleKeywords, titleErrors, titleHelp(source), "Leave empty for any title") {
                titleKeywords = it
            }
            KeywordFields("Keywords in text", textKeywords, textErrors, textHelp(source), "Leave empty for any text") {
                textKeywords = it
            }
            if (candidate.matchesWholeApp) WholeAppWarning(candidate.packageName)
            // Rules made from a notification fill in both boxes, which is often stricter than needed.
            Text(
                "Often just one of these two boxes is enough. If the title keeps changing, as in many text " +
                    "messages, leave it empty and put a word like “promotion” in the text box. If the title " +
                    "stays the same, like “Try the trending”, keep it and leave the text box empty.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Keywords are found anywhere, so “sale” also catches “Big sale today”. " +
                    (if (ignoreCase) "Capital letters don’t matter. " else "") +
                    "Some symbols, such as ^ and \\d+, have special meanings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = { showGuide = true }) { Text("How to write patterns") }

            // Capitals never matter in new rules. Only rules from older versions, where this could be
            // unticked, still show it, so they keep working as they were and can be changed.
            if (!initial.ignoreCase) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = ignoreCase, onCheckedChange = { ignoreCase = it })
                    Text("Ignore capitalization", Modifier.clickable { ignoreCase = !ignoreCase })
                }
            }
            // A rule that's still being made has nothing to turn off yet.
            if (!isNew) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rule enabled", Modifier.weight(1f))
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }
            }
            if (candidate.isEmpty) {
                Text("Fill in at least one box: the app, or keywords in the title or text.", color = MaterialTheme.colorScheme.error)
            }

            HorizontalDivider()
            MatchPreview(candidate.takeIf { canSave })
        }
    }

    if (pickingApp) {
        AppPickerDialog(
            onPick = { packageName = it; pickingApp = false },
            onDismiss = { pickingApp = false },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this rule?") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Explains the title box, with the title of the notification the rule is being made from if there is one. */
private fun titleHelp(source: NotificationInfo?): String = when {
    source == null -> "Words in its bold first line."
    source.title.isBlank() -> "This notification has no title."
    else -> "This notification’s title: “${excerpt(source.title)}”."
} + " Leave empty for any title."

/** Like [titleHelp], for the text box. */
private fun textHelp(source: NotificationInfo?): String = when {
    source == null -> "Words in the message below the title."
    source.text.isBlank() -> "This notification has no text."
    else -> "This notification’s text: “${excerpt(source.text)}”."
} + " Leave empty for any text."

/** Shown while a rule has an app and no keywords, which is easy to end up with by accident. */
@Composable
private fun WholeAppWarning(packageName: String) {
    val app = AppLabels.get(LocalContext.current, packageName) ?: packageName
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Text(
            "This will hide every notification from $app. To hide only some, add a keyword above.",
            Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** What a rule is and what its boxes mean, for someone making one for the first time. */
@Composable
private fun Instructions(initial: Rule) {
    Text(
        if (initial.matchesWholeApp) {
            "The notification you picked has no title or text, so this filtering rule is only filled in with its " +
                "app. Add a keyword unless you want to hide everything from that app."
        } else if (!initial.isEmpty) {
            "This filtering rule is filled in to hide the notification you picked, and others like it. " +
                "Save it as it is, or change the boxes to hide more or fewer notifications."
        } else {
            "A filtering rule hides notifications as they arrive. Fill in one or more boxes to choose which " +
                "ones. If you fill in several, a notification has to match all of them to be hidden."
        },
        style = MaterialTheme.typography.bodyMedium,
    )
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Parts of a notification", style = MaterialTheme.typography.labelLarge)
            NotificationPart("App", "Example Shop", MaterialTheme.typography.bodySmall)
            NotificationPart("Title", "Flash sale", MaterialTheme.typography.titleMedium)
            NotificationPart("Text", "50% off everything today only", MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun NotificationPart(label: String, example: String, style: TextStyle) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            Modifier.width(56.dp),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(example, style = style)
    }
}

/**
 * A box for each of [keywords], any of which can match, with a button to add another. [errors] has an entry
 * for each keyword. A keyword can also be a pattern. [placeholder] says what leaving the only box empty does.
 */
@Composable
internal fun KeywordFields(
    label: String,
    keywords: List<String>,
    errors: List<String?>,
    help: String?,
    placeholder: String,
    onChange: (List<String>) -> Unit,
) {
    val lastBox = remember { FocusRequester() }
    var lastFocused by remember { mutableStateOf(false) }
    var justAdded by remember { mutableStateOf(false) }
    val button = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val several = keywords.size > 1
    val showButton = several || keywords.first().isNotBlank()

    LaunchedEffect(keywords.size) {
        if (justAdded) lastBox.requestFocus()
        justAdded = false
    }
    // Only the line being typed is kept above the keyboard by default, which would hide the button.
    LaunchedEffect(lastFocused, showButton, keywords.size) {
        if (!lastFocused || !showButton) return@LaunchedEffect
        snapshotFlow { keyboard.getBottom(density) }.collectLatest {
            delay(100) // until the keyboard has stopped moving
            button.bringIntoView()
        }
    }
    Column {
        keywords.forEachIndexed { index, keyword ->
            val error = errors[index]
            if (index > 0) {
                Text("or", Modifier.padding(start = 16.dp, top = 4.dp), style = MaterialTheme.typography.titleMedium)
            }
            OutlinedTextField(
                value = keyword,
                onValueChange = { new -> onChange(keywords.mapIndexed { i, old -> if (i == index) new else old }) },
                label = { Text(if (index == 0) label else "Another keyword") },
                placeholder = { Text(if (several) "Type a keyword" else placeholder) },
                isError = error != null,
                supportingText = (error ?: help.takeIf { index == 0 })?.let { { Text(it) } },
                trailingIcon = if (several) {
                    {
                        IconButton(onClick = { onChange(keywords.filterIndexed { i, _ -> i != index }) }) {
                            Icon(Icons.Default.Close, "Remove this keyword")
                        }
                    }
                } else {
                    null
                },
                textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.fillMaxWidth().then(
                    if (index == keywords.lastIndex) {
                        Modifier.focusRequester(lastBox).onFocusChanged { lastFocused = it.isFocused }
                    } else {
                        Modifier
                    },
                ),
            )
        }
        if (showButton) {
            TextButton(
                onClick = {
                    justAdded = true
                    // Keyboards add a space after a suggested word, which would be looked for too.
                    onChange(keywords.map { it.trimEnd() } + "")
                },
                enabled = errors.all { it == null } && keywords.none { it.isBlank() },
                modifier = Modifier.bringIntoViewRequester(button),
            ) { Text("Add another keyword") }
        }
    }
}

/** Shows which of the notifications we know about, in the shade or already filtered, this rule matches. */
@Composable
private fun MatchPreview(rule: Rule?) {
    val recent by Store.recent.collectAsState()
    val filtered by Store.filtered.collectAsState()
    var matches by remember { mutableStateOf<List<NotificationInfo>?>(null) }
    val sample = remember(recent, filtered) { (recent + filtered).distinctBy { it.key }.sortedByDescending { it.postTime } }

    LaunchedEffect(rule, sample) {
        matches = null
        val compiled = rule?.compileOrNull() ?: return@LaunchedEffect
        delay(300) // debounce typing
        matches = withContext(Dispatchers.Default) { sample.filter(compiled::matches) }
    }

    Text("Preview", style = MaterialTheme.typography.titleMedium)
    val result = matches
    when {
        rule == null -> Text("Complete the rule above to see what it matches.", style = MaterialTheme.typography.bodyMedium)
        result == null -> CircularProgressIndicator()
        else -> {
            Text(
                "Matches ${result.size} of the ${sample.size} notifications in your Recent and Filtered tabs",
                style = MaterialTheme.typography.bodyMedium,
            )
            result.take(PREVIEW_LIMIT).forEach { NotificationRow(it) }
            if (result.size > PREVIEW_LIMIT) Text("…and ${result.size - PREVIEW_LIMIT} more")
        }
    }
}

@Composable
private fun AppPickerDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val recent by Store.recent.collectAsState()
    val filtered by Store.filtered.collectAsState()
    var apps by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val seen = (recent + filtered).map { it.packageName }
        apps = withContext(Dispatchers.IO) { AppLabels.installedApps(context, seen) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Choose app") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val list = apps
                if (list == null) {
                    CircularProgressIndicator(Modifier.padding(16.dp))
                } else {
                    val shown = list.filter { (label, pkg) ->
                        query.isBlank() || label.contains(query, ignoreCase = true) || pkg.contains(query, ignoreCase = true)
                    }
                    LazyColumn(Modifier.heightIn(max = 400.dp)) {
                        item {
                            ListItem(headlineContent = { Text("Any app") }, modifier = Modifier.clickable { onPick("") })
                        }
                        items(shown, key = { it.second }) { (label, pkg) ->
                            ListItem(
                                headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingContent = { Text(pkg, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.clickable { onPick(pkg) },
                            )
                        }
                    }
                }
            }
        },
    )
}
