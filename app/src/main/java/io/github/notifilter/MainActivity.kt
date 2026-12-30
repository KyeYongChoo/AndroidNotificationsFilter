package io.github.notifilter

import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.app.NotificationManagerCompat
import io.github.notifilter.ui.HomeScreen
import io.github.notifilter.ui.NotiFilterTheme
import io.github.notifilter.ui.ProvideTourTargets
import io.github.notifilter.ui.RuleEditor
import io.github.notifilter.ui.TAB_FILTERED
import io.github.notifilter.ui.TAB_RECENT
import io.github.notifilter.ui.TAB_RULES
import io.github.notifilter.ui.TileHint
import io.github.notifilter.ui.TileHintDialog
import io.github.notifilter.ui.TourOverlay
import io.github.notifilter.ui.TourStep
import io.github.notifilter.ui.TourTarget
import io.github.notifilter.ui.TourTargets

class MainActivity : ComponentActivity() {
    private var hasAccess by mutableStateOf(false)
    private var tab by mutableIntStateOf(0)
    private var editing by mutableStateOf<Editing?>(null)
    private var tileHint by mutableStateOf<TileHint?>(null)
    private var query by mutableStateOf("")

    /** Reopened with the Tutorial button; first-time users get the tutorial without asking (see [Store.tutorialSeen]). */
    private var replayingTutorial by mutableStateOf(false)
    /** How far the tutorial has got beyond what the screen itself shows (see [tourStep]). */
    private var tourProgress by mutableStateOf(TourProgress.Start)
    /** The rule made during the tutorial, which the Rules step points at. */
    private var tourRuleId by mutableStateOf<String?>(null)
    private val tourTargets = TourTargets()

    /** Tutorial milestones, in order. The steps that only explain something end with a Next button. */
    private enum class TourProgress { Start, SavedRule, SawFiltered, SawRule, SawAddButton }

    /** Opened from the Quick Settings tile: finish after saving so the user lands back where they were. */
    private var fromTile = false

    /** [source] is the notification a new rule is being made from, if any. */
    private data class Editing(val rule: Rule, val isNew: Boolean, val source: NotificationInfo? = null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent {
            NotiFilterTheme {
                val tutorialSeen by Store.tutorialSeen.collectAsState()
                val touring = !tutorialSeen || replayingTutorial
                Box(Modifier.fillMaxSize()) {
                    ProvideTourTargets(tourTargets) { Screens(touring) }
                    if (touring) {
                        val recent by Store.recent.collectAsState()
                        val filtered by Store.filtered.collectAsState()
                        val rules by Store.rules.collectAsState()
                        val step = tourStep(
                            recentEmpty = recent.isEmpty(),
                            filteredEmpty = filtered.isEmpty(),
                            ruleExists = rules.any { it.id == tourRuleId },
                        )
                        step?.let {
                            TourOverlay(
                                it,
                                tourTargets,
                                onAction = {
                                    val next = TourProgress.entries.getOrNull(tourProgress.ordinal + 1)
                                    if (next == null) endTour() else tourProgress = next
                                },
                                onSkip = ::endTour,
                            )
                        }
                    }
                }
                tileHint?.let { TileHintDialog(it, onDismiss = { tileHint = null }) }
            }
        }
    }

    /** The home screen, or the rule editor while one is open. */
    @Composable
    private fun Screens(touring: Boolean) {
        val current = editing
        if (current == null) {
            HomeScreen(
                hasAccess = hasAccess,
                tab = tab,
                onTabChange = { tab = it },
                onOpenAccessSettings = ::openAccessSettings,
                onEditRule = { rule, isNew -> editing = Editing(rule, isNew) },
                onFilterNotification = { editing = Editing(ruleFrom(it), isNew = true, source = it) },
                onAddTile = if (Build.VERSION.SDK_INT >= 33) {
                    {
                        requestAddTile(
                            AddRuleTileService::class.java, R.string.tile_add_rule, R.drawable.ic_tile_add,
                            "When an unwanted notification arrives, tap this tile and pick the notification " +
                                "to make a rule that hides it.",
                        )
                    }
                } else {
                    null
                },
                onAddPauseTile = if (Build.VERSION.SDK_INT >= 33) {
                    {
                        requestAddTile(
                            ToggleTileService::class.java, R.string.tile_toggle, R.drawable.ic_tile_filter,
                            "Tap this tile to pause or resume filtering. While it’s off, no notifications are hidden.",
                        )
                    }
                } else {
                    null
                },
                onOpenNotification = ::openFiltered,
                onShowTutorial = ::startTour,
                tourRuleId = tourRuleId.takeIf { touring && tourProgress == TourProgress.SawFiltered },
                query = query,
                onQueryChange = { query = it },
            )
        } else {
            BackHandler { editing = null }
            key(current.rule.id) {
                RuleEditor(
                    initial = current.rule,
                    isNew = current.isNew,
                    source = current.source,
                    onSave = ::saveRule,
                    onDelete = {
                        Store.deleteRule(current.rule.id)
                        editing = null
                    },
                    onBack = { editing = null },
                )
            }
        }
    }

    private fun startTour() {
        tourProgress = TourProgress.Start
        tourRuleId = null
        // Searching could hide the notification the tutorial points at.
        query = ""
        replayingTutorial = true
    }

    private fun endTour() {
        Store.setTutorialSeen()
        replayingTutorial = false
    }

    /**
     * The tutorial's current step, worked out from what's on screen, so it keeps up with whatever
     * the user does (going back, switching tabs, granting access in Settings) instead of assuming
     * they followed the arrow. Null hides the tutorial for now, e.g. while editing an existing rule.
     */
    private fun tourStep(recentEmpty: Boolean, filteredEmpty: Boolean, ruleExists: Boolean): TourStep? {
        editing?.let {
            // Only the editor opened from a notification is part of the tutorial; anything else
            // (editing a rule, or + later on) is left alone until the user comes back.
            return if (it.isNew && tourProgress == TourProgress.Start) {
                TourStep(
                    if (it.rule.matchesWholeApp) {
                        "That notification has no title or text, so this rule would hide everything from its app. " +
                            "Go back and pick another one, or tap Save to practise and delete the rule afterwards."
                    } else {
                        "This rule is already filled in. Tap Save to hide that notification and others like it. " +
                            "Just practising? You can delete the rule afterwards."
                    },
                    TourTarget.SaveRule,
                )
            } else {
                null
            }
        }
        if (!hasAccess) {
            return TourStep(
                "Welcome! First, tap Grant access and switch NotiFilter on. Android shows the same warning " +
                    "for every app that reads notifications.",
                TourTarget.GrantAccess,
            )
        }
        return when (tourProgress) {
            TourProgress.Start -> when {
                tab != TAB_RECENT -> TourStep(
                    "Rules decide which notifications are hidden. Let’s make one from a notification you have " +
                        "now. Tap Recent.",
                    TourTarget.RecentTab,
                )
                recentEmpty -> TourStep(
                    "Your notification shade is empty. When a notification you don’t want arrives, come back here " +
                        "and tap it. Tap Next to see the rest of the app.",
                    action = "Next",
                )
                else -> TourStep(
                    "Tap a notification to hide it and others like it. None you want to hide? Pick any one to " +
                        "practise, as you can delete the rule afterwards, or tap Next to just look around.",
                    TourTarget.List,
                    pointAt = TourTarget.FirstRow,
                    action = "Next",
                )
            }
            TourProgress.SavedRule -> if (tab != TAB_FILTERED) {
                TourStep(
                    if (tourRuleId != null) {
                        "Rule saved! Notifications it hides go to Filtered. Tap it to have a look."
                    } else {
                        "Notifications your rules hide go to Filtered. Tap it to have a look."
                    },
                    TourTarget.FilteredTab,
                )
            } else {
                TourStep(
                    if (filteredEmpty) {
                        "From now on, notifications your rules hide are listed here. Tap one to see the rule " +
                            "that hid it, or tap Open to see the notification itself."
                    } else {
                        "Notifications your rules hide are listed here. Tap one to see the rule that hid it, " +
                            "or tap Open to see the notification itself."
                    },
                    TourTarget.List,
                    pointAt = if (filteredEmpty) null else TourTarget.FirstRow,
                    action = "Next",
                )
            }
            TourProgress.SawFiltered -> if (tab != TAB_RULES) {
                TourStep("Your rules live in the Rules tab. Tap it.", TourTarget.RulesTab)
            } else {
                TourStep(
                    if (ruleExists) {
                        "Here’s the rule you just made. Tap it to change what it hides, or to delete it with the " +
                            "bin at the top. Its switch turns it off for a while."
                    } else {
                        "Your rules are listed here. Tap a rule to change or delete it, or use its switch to " +
                            "turn it off for a while."
                    },
                    TourTarget.List,
                    pointAt = TourTarget.NewRule,
                    action = "Next",
                )
            }
            TourProgress.SawRule -> if (tab != TAB_RULES) {
                TourStep("Go back to the Rules tab. Tap it.", TourTarget.RulesTab)
            } else {
                TourStep(
                    "You can also write a rule from scratch with +, for example to hide everything from one app.",
                    TourTarget.AddRule,
                    action = "Next",
                )
            }
            TourProgress.SawAddButton -> TourStep(
                "That’s it! Tap Tutorial whenever you want to see this again.",
                TourTarget.Tutorial,
                action = "Done",
                last = true,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        hasAccess = NotificationManagerCompat.getEnabledListenerPackages(this).contains(packageName)
    }

    private fun handleIntent(intent: Intent) {
        if (intent.getBooleanExtra(EXTRA_PICK_NOTIFICATION, false)) {
            fromTile = true
            editing = null
            tab = TAB_RECENT
        }
    }

    private fun saveRule(rule: Rule) {
        if (editing?.isNew == true && tourProgress == TourProgress.Start) {
            tourProgress = TourProgress.SavedRule
            tourRuleId = rule.id
        }
        Store.saveRule(rule)
        Toast.makeText(this, "Rule saved", Toast.LENGTH_SHORT).show()
        editing = null
        if (fromTile) {
            fromTile = false
            finish()
        }
    }

    private fun openAccessSettings() {
        val component = ComponentName(this, FilterListenerService::class.java).flattenToString()
        val detail = if (Build.VERSION.SDK_INT >= 30) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component)
        } else {
            null
        }
        try {
            startActivity(detail ?: Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
    }

    /**
     * Opens a filtered notification the way tapping it in the shade would have. Android only lends us
     * that action while the app is running, so older entries open the notification's app instead.
     */
    private fun openFiltered(n: NotificationInfo) {
        Store.tapAction(n)?.let { action ->
            try {
                action.send(this, 0, null, null, null, null, tapActionOptions())
                return
            } catch (_: PendingIntent.CanceledException) {
                // The app withdrew it, e.g. the message was deleted. Opening the app is the next best thing.
            }
        }
        val launch = packageManager.getLaunchIntentForPackage(n.packageName)
        if (launch != null) {
            startActivity(launch)
        } else {
            Toast.makeText(this, "Couldn’t open ${n.appLabel}", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Android 14+ only lets another app's PendingIntent start an activity if the sender vouches for it.
     * We're on screen because the user just tapped Open, so we do.
     */
    private fun tapActionOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < 34) return null
        val mode = if (Build.VERSION.SDK_INT >= 36) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            @Suppress("DEPRECATION")
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
    }

    @RequiresApi(33)
    private fun requestAddTile(service: Class<out TileService>, @StringRes label: Int, @DrawableRes icon: Int, usage: String) {
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, service),
            getString(label),
            Icon.createWithResource(this, icon),
            mainExecutor,
        ) { result ->
            // Android puts a requested tile at the end of Quick Settings and apps can't move it,
            // so explain where to find it rather than leaving the user to hunt for it.
            when (result) {
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> tileHint = TileHint(
                    label = getString(label),
                    usage = usage,
                    icon = icon,
                    alreadyAdded = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED,
                )
                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> Unit
                else -> Toast.makeText(
                    this, "Couldn’t add the tile. Add it by editing your Quick Settings.", Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    companion object {
        const val EXTRA_PICK_NOTIFICATION = "io.github.notifilter.PICK_NOTIFICATION"
    }
}
