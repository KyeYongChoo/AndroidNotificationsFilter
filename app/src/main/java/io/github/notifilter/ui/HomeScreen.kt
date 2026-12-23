package io.github.notifilter.ui

import android.content.Context
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.notifilter.AppLabels
import io.github.notifilter.NotificationInfo
import io.github.notifilter.Rule
import io.github.notifilter.Store
import io.github.notifilter.ruleFrom
import org.json.JSONException

const val TAB_RULES = 0
const val TAB_RECENT = 1
const val TAB_FILTERED = 2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    hasAccess: Boolean,
    tab: Int,
    onTabChange: (Int) -> Unit,
    onOpenAccessSettings: () -> Unit,
    onEditRule: (rule: Rule, isNew: Boolean) -> Unit,
    onAddTile: (() -> Unit)?,
    onAddPauseTile: (() -> Unit)?,
    onOpenNotification: (NotificationInfo) -> Unit,
    onShowTutorial: () -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    /** While the tutorial shows off the rule it made, that rule's id, so the list can scroll to it. */
    tourRuleId: String? = null,
) {
    val context = LocalContext.current
    val rules by Store.rules.collectAsState()
    val recent by Store.recent.collectAsState()
    val filtered by Store.filtered.collectAsState()
    val enabled by Store.enabled.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        context.contentResolver.openOutputStream(uri)?.use { it.write(Store.exportRules().encodeToByteArray()) }
        Toast.makeText(context, "Exported ${rules.size} rules", Toast.LENGTH_SHORT).show()
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val message = try {
            val json = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }.orEmpty()
            "Imported ${Store.importRules(json)} rules"
        } catch (_: JSONException) {
            "That file doesn’t contain NotiFilter rules"
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // The search bar narrows every tab to what matches; the lists below only ever show these.
    val search = query.trim()
    val shownRules = remember(rules, search) { if (search.isEmpty()) rules else rules.filter { it.matches(search, context) } }
    val shownRecent = remember(recent, search) { if (search.isEmpty()) recent else recent.filter { it.matches(search) } }
    val shownFiltered = remember(filtered, search) { if (search.isEmpty()) filtered else filtered.filter { it.matches(search) } }

    // Selection mode, entered with a list's Select button or by long-pressing an item, picks rules (by
    // id) or Filtered entries (by notification key). Recent has none: it mirrors the notification
    // shade, so there's nothing to remove. Only items the search shows can be selected, so a bulk
    // action never touches something hidden by the search.
    var selectMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val ruleIds = rules.map { it.id }.toSet()
    val selectable = when (tab) {
        TAB_RULES -> shownRules.map { it.id }.toSet()
        TAB_FILTERED -> shownFiltered.map { it.key }.toSet()
        else -> emptySet()
    }
    val selection = selected intersect selectable
    val selecting = selectMode && selectable.isNotEmpty()
    val startSelecting = { selectMode = true }
    val stopSelecting = { selectMode = false; selected = emptySet() }
    val toggleSelected = { id: String ->
        selectMode = true
        selected = if (id in selection) selection - id else selection + id
    }
    var pendingDelete by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(tab, selectable.isEmpty()) { stopSelecting() }
    BackHandler(enabled = search.isNotEmpty()) { onQueryChange("") }
    BackHandler(enabled = selecting) { stopSelecting() }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    if (selecting) {
                        IconButton(onClick = stopSelecting) { Icon(Icons.Default.Close, "Cancel selection") }
                    }
                },
                title = { Text(if (selecting) "${selection.size} selected" else "NotiFilter") },
                colors = if (selecting) {
                    TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                } else {
                    TopAppBarDefaults.topAppBarColors()
                },
                actions = {
                    if (selecting) {
                        if (selection.size < selectable.size) {
                            TextButton(onClick = { selected = selectable }) { Text("Select all") }
                        }
                        return@TopAppBar
                    }
                    TextButton(onClick = onShowTutorial, Modifier.tourTarget(TourTarget.Tutorial)) { Text("Tutorial") }
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (onAddTile != null) {
                            DropdownMenuItem(
                                text = { Text("Add Quick Settings tile") },
                                onClick = { menuOpen = false; onAddTile() },
                            )
                        }
                        if (onAddPauseTile != null) {
                            DropdownMenuItem(
                                text = { Text("Add Pause tile") },
                                onClick = { menuOpen = false; onAddPauseTile() },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Export rules") },
                            onClick = { menuOpen = false; exporter.launch("notifilter-rules.json") },
                        )
                        DropdownMenuItem(
                            text = { Text("Import rules") },
                            onClick = {
                                menuOpen = false
                                importer.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Delete all rules") },
                            enabled = rules.isNotEmpty(),
                            onClick = { menuOpen = false; pendingDelete = ruleIds },
                        )
                        DropdownMenuItem(
                            text = { Text("Privacy") },
                            onClick = { menuOpen = false; showPrivacy = true },
                        )
                    }
                },
            )
        },
        bottomBar = {
            if (selecting && tab == TAB_RULES) {
                BottomAppBar {
                    TextButton(
                        onClick = { Store.setRulesEnabled(selection, true); stopSelecting() },
                        enabled = selection.isNotEmpty(),
                    ) { Text("Turn on") }
                    TextButton(
                        onClick = { Store.setRulesEnabled(selection, false); stopSelecting() },
                        enabled = selection.isNotEmpty(),
                    ) { Text("Turn off") }
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { pendingDelete = selection },
                        enabled = selection.isNotEmpty(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text("Delete") }
                }
            } else if (selecting) {
                BottomAppBar {
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = { Store.removeFiltered(selection); stopSelecting() },
                        enabled = selection.isNotEmpty(),
                    ) { Text("Remove from list") }
                }
            }
        },
        floatingActionButton = {
            if (tab == TAB_RULES && !selecting) {
                FloatingActionButton(onClick = { onEditRule(Rule(), true) }, Modifier.tourTarget(TourTarget.AddRule)) {
                    Icon(Icons.Default.Add, "Add rule")
                }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            SearchBar(query, onQueryChange)
            if (!hasAccess) AccessCard(onOpenAccessSettings)
            // Hidden while selecting, so the master switch isn't mistaken for a bulk action.
            AnimatedVisibility(visible = !selecting) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (enabled) "Filtering is on" else "Filtering is paused",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Switch(checked = enabled, onCheckedChange = Store::setEnabled)
                }
            }
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == TAB_RULES,
                    onClick = { onTabChange(TAB_RULES) },
                    text = { Text("Rules") },
                    modifier = Modifier.tourTarget(TourTarget.RulesTab),
                )
                Tab(
                    selected = tab == TAB_RECENT,
                    onClick = { onTabChange(TAB_RECENT) },
                    text = { Text("Recent") },
                    modifier = Modifier.tourTarget(TourTarget.RecentTab),
                )
                Tab(
                    selected = tab == TAB_FILTERED,
                    onClick = { onTabChange(TAB_FILTERED) },
                    text = { Text("Filtered") },
                    modifier = Modifier.tourTarget(TourTarget.FilteredTab),
                )
            }
            when (tab) {
                TAB_RULES -> RulesList(
                    shownRules,
                    search = search,
                    tourRuleId = tourRuleId,
                    selecting = selecting,
                    selection = selection,
                    onSelect = startSelecting,
                    onEdit = { onEditRule(it, false) },
                    onToggleSelected = toggleSelected,
                )
                TAB_RECENT -> NotificationList(
                    items = shownRecent,
                    header = { RecentBanner() },
                    empty = when {
                        search.isNotEmpty() && recent.isNotEmpty() -> noMatches(search)
                        hasAccess -> "No notifications right now. This list shows what’s in your notification " +
                            "shade, so you can pick one and hide others like it."
                        else -> "Grant notification access first."
                    },
                    onClick = { onEditRule(ruleFrom(it), true) },
                    trailing = { n ->
                        FilledTonalButton(onClick = { onEditRule(ruleFrom(n), true) }) { Text("Filter") }
                    },
                )
                TAB_FILTERED -> NotificationList(
                    items = shownFiltered,
                    header = {
                        val count = if (search.isEmpty()) "${filtered.size}" else "${shownFiltered.size} of ${filtered.size}"
                        ListHeader(
                            if (selecting) {
                                "Tap notifications to select or unselect them."
                            } else {
                                "$count hidden by your rules. Tap one to see its rule."
                            },
                        ) {
                            if (!selecting) {
                                TextButton(onClick = startSelecting) { Text("Select") }
                                TextButton(onClick = Store::clearFiltered) { Text("Clear") }
                            }
                        }
                    },
                    empty = if (search.isNotEmpty() && filtered.isNotEmpty()) {
                        noMatches(search)
                    } else {
                        "Notifications hidden by your rules will show up here."
                    },
                    onClick = { n ->
                        val rule = rules.firstOrNull { it.id == n.ruleId }
                        if (rule != null) {
                            onEditRule(rule, false)
                        } else {
                            Toast.makeText(context, "The rule that hid this has been deleted", Toast.LENGTH_SHORT).show()
                        }
                    },
                    selecting = selecting,
                    selection = selection,
                    onToggleSelected = toggleSelected,
                    trailing = { n -> OpenButton(n, onClick = { onOpenNotification(n) }) },
                )
            }
        }
    }

    pendingDelete?.let { ids ->
        val all = ids.size == rules.size && ids.size > 1
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = {
                Text(
                    when {
                        all -> "Delete all ${ids.size} rules?"
                        ids.size == 1 -> "Delete this rule?"
                        else -> "Delete ${ids.size} rules?"
                    }
                )
            },
            text = { Text(if (all) "This can’t be undone. To keep a copy, use Export rules first." else "This can’t be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        Store.deleteRules(ids)
                        pendingDelete = null
                        stopSelecting()
                    },
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            confirmButton = { TextButton(onClick = { showPrivacy = false }) { Text("OK") } },
            title = { Text("Privacy") },
            text = {
                Text(
                    "Your notifications never leave your phone. NotiFilter doesn’t have permission to use the " +
                        "internet, so Android blocks it from sending anything.\n\n" +
                        "Your rules and your lists of recent and filtered notifications are stored in the app’s " +
                        "private storage, which other apps can’t read. They aren’t included in cloud backups.\n\n" +
                        "To check the permissions yourself, open Settings → Apps → NotiFilter → Permissions, or " +
                        "look under About this app → App permissions in the Play Store. The source code is also " +
                        "public, so anyone can inspect it."
                )
            },
        )
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp),
        placeholder = { Text("Search rules and notifications") },
        leadingIcon = { Icon(Icons.Default.Search, null) },
        trailingIcon = if (query.isEmpty()) {
            null
        } else {
            { IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Default.Close, "Clear search") } }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    )
}

private fun noMatches(search: String) = "Nothing matches “$search”."

/** Whether the search text appears in the rule's app or patterns. */
private fun Rule.matches(search: String, context: Context): Boolean {
    val app = packageName.takeIf { it.isNotBlank() }?.let { AppLabels.get(context, it) }
    return listOfNotNull(packageName, app, titlePattern, textPattern)
        .any { it.contains(search, ignoreCase = true) }
}

/** Whether the search text appears in the notification's app, title, text or the rule that hid it. */
private fun NotificationInfo.matches(search: String): Boolean =
    listOfNotNull(appLabel, packageName, title, text, ruleName).any { it.contains(search, ignoreCase = true) }

@Composable
private fun AccessCard(onOpenAccessSettings: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Notification access needed", style = MaterialTheme.typography.titleMedium)
            Text(
                "NotiFilter needs to read notifications to dismiss the ones matching your rules. " +
                    "If Android says this is a restricted setting, open App info → ⋮ → " +
                    "Allow restricted settings first.",
                style = MaterialTheme.typography.bodyMedium,
            )
            // Android's consent dialog for notification access lists every capability it bundles
            // (replying, answering calls, Do Not Disturb), and apps can't change it, so set expectations here.
            Text(
                "Android will warn that NotiFilter could reply to messages, answer calls and change " +
                    "Do Not Disturb. It shows that same warning for every app with notification access. " +
                    "NotiFilter only uses it to dismiss notifications that match your rules, and it has no " +
                    "internet permission, so nothing can leave your phone.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onOpenAccessSettings, Modifier.tourTarget(TourTarget.GrantAccess)) { Text("Grant access") }
        }
    }
}

@Composable
private fun RulesList(
    rules: List<Rule>,
    search: String,
    tourRuleId: String?,
    selecting: Boolean,
    selection: Set<String>,
    onSelect: () -> Unit,
    onEdit: (Rule) -> Unit,
    onToggleSelected: (id: String) -> Unit,
) {
    if (rules.isEmpty() && search.isNotEmpty()) {
        EmptyText(noMatches(search))
        return
    }
    if (rules.isEmpty()) {
        EmptyText(
            "No filtering rules yet. Rules decide which notifications are hidden.\n\n" +
                "To make one, pick a notification in the Recent tab, or tap + to start from scratch."
        )
        return
    }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    // New rules go at the end, so bring the tutorial's rule into view for it to point at.
    LaunchedEffect(tourRuleId) {
        val index = rules.indexOfFirst { it.id == tourRuleId }
        if (index >= 0) listState.animateScrollToItem(index)
    }
    ListHeader(
        if (selecting) {
            "Tap rules to select or unselect them."
        } else {
            "Filtering rules: a notification that matches any of these is hidden. Tap one to change it."
        },
    ) {
        if (!selecting) TextButton(onClick = onSelect) { Text("Select") }
    }
    HorizontalDivider()
    LazyColumn(
        Modifier.tourTarget(TourTarget.List),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rules, key = { it.id }) { rule ->
            val isSelected = rule.id in selection
            Card(
                Modifier
                    .then(if (rule.id == tourRuleId) Modifier.tourTarget(TourTarget.NewRule) else Modifier)
                    .fillMaxWidth()
                    .clip(CardDefaults.shape)
                    .combinedClickable(
                        onClick = { if (selecting) onToggleSelected(rule.id) else onEdit(rule) },
                        onLongClickLabel = "Select",
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onToggleSelected(rule.id)
                        },
                    ),
                colors = if (isSelected) {
                    CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                } else {
                    CardDefaults.cardColors()
                },
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selecting) {
                        Checkbox(checked = isSelected, onCheckedChange = { onToggleSelected(rule.id) })
                        Spacer(Modifier.width(8.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val app = rule.packageName.takeIf { it.isNotBlank() }
                        Text(
                            app?.let { AppLabels.get(context, it) ?: it } ?: "Any app",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (app != null && rule.titlePattern.isBlank() && rule.textPattern.isBlank()) {
                            Text("Every notification", style = MaterialTheme.typography.bodySmall)
                        }
                        if (rule.titlePattern.isNotBlank()) PatternLine("Title", rule.titlePattern)
                        if (rule.textPattern.isNotBlank()) PatternLine("Text", rule.textPattern)
                        if (rule.enabled && rule.compileOrNull() == null) {
                            Text("This rule has a mistake in it, so it isn’t used", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    // Hidden while selecting so a stray tap can't flip a rule; use Turn on / Turn off instead.
                    if (!selecting) {
                        // LazyColumn reuses rows (even a rule's own row from before it was turned on or
                        // off off-screen), and the Material 3 switch keeps its thumb animation across
                        // that, so it would visibly slide from the old state. Remembered values are
                        // reset when a row is reused, so keying on one gives reused rows a fresh switch
                        // while a switch the user flips still slides.
                        val switchInstance = remember { Any() }
                        key(switchInstance) {
                            Switch(checked = rule.enabled, onCheckedChange = { Store.saveRule(rule.copy(enabled = it)) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatternLine(label: String, pattern: String) {
    Text(
        "$label: $pattern",
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun NotificationList(
    items: List<NotificationInfo>,
    header: @Composable () -> Unit,
    empty: String,
    onClick: (NotificationInfo) -> Unit,
    trailing: @Composable (NotificationInfo) -> Unit,
    selecting: Boolean = false,
    selection: Set<String> = emptySet(),
    /** Null if this list's items can't be selected. */
    onToggleSelected: ((key: String) -> Unit)? = null,
) {
    if (items.isEmpty()) {
        EmptyText(empty)
        return
    }
    val sorted = remember(items) { items.sortedByDescending { it.postTime } }
    val haptics = LocalHapticFeedback.current
    Column {
        header()
        HorizontalDivider()
        LazyColumn(Modifier.tourTarget(TourTarget.List)) {
            itemsIndexed(sorted, key = { _, n -> n.key }) { i, n ->
                val isSelected = n.key in selection
                NotificationRow(
                    n,
                    Modifier.then(if (i == 0) Modifier.tourTarget(TourTarget.FirstRow) else Modifier).combinedClickable(
                        onClick = { if (selecting) onToggleSelected?.invoke(n.key) else onClick(n) },
                        onLongClickLabel = "Select",
                        onLongClick = onToggleSelected?.let { toggle ->
                            {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggle(n.key)
                            }
                        },
                    ),
                    selected = isSelected,
                    leading = if (selecting) {
                        { Checkbox(checked = isSelected, onCheckedChange = { onToggleSelected?.invoke(n.key) }) }
                    } else {
                        null
                    },
                    // Hidden while selecting so a stray tap can't open an app.
                    trailing = if (selecting) null else { { trailing(n) } },
                )
                HorizontalDivider()
            }
        }
    }
}

/** Says what a list is for, with its [actions] beside it. */
@Composable
private fun ListHeader(text: String, actions: @Composable () -> Unit) {
    // A fixed minimum height so the header doesn't shrink when its buttons hide during selection.
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        actions()
    }
}

/** The Recent tab's instructions, coloured so they can't be mistaken for one of the notifications below. */
@Composable
private fun RecentBanner() {
    Surface(color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text("Which notification do you want to hide?", style = MaterialTheme.typography.titleMedium)
            Text(
                "Tap Filter to make a rule from it. This list shows what’s in your notification shade now.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
fun NotificationRow(
    n: NotificationInfo,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        modifier = modifier,
        colors = if (selected) {
            ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            ListItemDefaults.colors()
        },
        leadingContent = leading,
        trailingContent = trailing,
        overlineContent = {
            val time = DateUtils.getRelativeTimeSpanString(n.postTime).toString()
            Text(listOfNotNull(n.appLabel, time, n.ruleName?.let { "rule: $it" }).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        headlineContent = { Text(n.title.ifBlank { "(no title)" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = if (n.text.isBlank()) null else {
            { Text(n.text, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        },
    )
}

/**
 * Opens a filtered notification. Shown whenever there's somewhere to go: the notification's own tap
 * action if we still have it, otherwise its app, so users never have to know which one they'll get.
 */
@Composable
private fun OpenButton(n: NotificationInfo, onClick: () -> Unit) {
    val context = LocalContext.current
    val canOpen = remember(n.key, n.postTime) {
        Store.tapAction(n) != null || context.packageManager.getLaunchIntentForPackage(n.packageName) != null
    }
    if (canOpen) TextButton(onClick = onClick) { Text("Open") }
}

@Composable
private fun EmptyText(text: String) {
    Column(
        Modifier.fillMaxWidth().tourTarget(TourTarget.List).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(32.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
