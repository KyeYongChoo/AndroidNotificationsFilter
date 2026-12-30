package io.github.notifilter

import java.util.UUID
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * A filter rule. Every non-blank condition must match for the rule to apply; blank conditions are
 * ignored. Patterns are Java regular expressions and match anywhere in the text (use ^ and $ to
 * anchor).
 */
data class Rule(
    val id: String = UUID.randomUUID().toString(),
    val enabled: Boolean = true,
    /** Exact package name of the posting app, or blank for any app. */
    val packageName: String = "",
    val titlePattern: String = "",
    val textPattern: String = "",
    val ignoreCase: Boolean = true,
) {
    /** A rule without conditions would match every notification, so it is never applied. */
    val isEmpty: Boolean
        get() = packageName.isBlank() && titlePattern.isBlank() && textPattern.isBlank()

    /** Whether the rule only looks at the app, so it hides everything that app posts. */
    val matchesWholeApp: Boolean
        get() = packageName.isNotBlank() && titlePattern.isBlank() && textPattern.isBlank()

    /** What the rule looks for, in one line, to tell it apart from others where its app is already shown. */
    val summary: String
        get() = titlePattern.ifBlank { textPattern.ifBlank { "everything from this app" } }

    val flags: Int
        get() = if (ignoreCase) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0

    /** Returns null if the rule is empty or one of its patterns is invalid. */
    fun compileOrNull(): CompiledRule? {
        if (isEmpty) return null
        return try {
            CompiledRule(this, compile(titlePattern), compile(textPattern))
        } catch (_: PatternSyntaxException) {
            null
        }
    }

    private fun compile(pattern: String): Pattern? =
        if (pattern.isBlank()) null else Pattern.compile(pattern, flags)
}

class CompiledRule(val rule: Rule, private val title: Pattern?, private val text: Pattern?) {
    fun matches(n: NotificationInfo): Boolean {
        if (rule.packageName.isNotBlank() && rule.packageName.trim() != n.packageName) return false
        if (title != null && !title.matcher(n.title).find()) return false
        if (text != null && !text.matcher(n.text).find()) return false
        return true
    }
}

fun compileAll(rules: List<Rule>): List<CompiledRule> =
    rules.filter { it.enabled }.mapNotNull { it.compileOrNull() }

/** Human-readable error for an invalid pattern, or null if it is valid (or blank). */
fun patternError(pattern: String, ignoreCase: Boolean): String? {
    if (pattern.isBlank()) return null
    return try {
        Pattern.compile(pattern, Rule(ignoreCase = ignoreCase).flags)
        null
    } catch (e: PatternSyntaxException) {
        e.description ?: "Invalid regular expression"
    }
}

/**
 * Splits [pattern] at each “or” (|) into its keywords, so each can have its own box. There's always at least
 * one, which may be blank. A | that isn't an “or” between whole keywords, as in \\| or (a|b), is left alone.
 */
fun splitKeywords(pattern: String): List<String> {
    val parts = mutableListOf<String>()
    var start = 0
    var i = 0
    var groups = 0 // how many ( are open
    var sets = 0 // how many [ are open
    while (i < pattern.length) {
        when (pattern[i]) {
            '\\' -> {
                // \Q makes everything up to \E ordinary text.
                if (pattern.startsWith("\\Q", i)) i = pattern.indexOf("\\E", i).takeIf { it >= 0 } ?: pattern.length
                i++ // skip the character after the \ too
            }
            '[' -> sets++
            ']' -> if (sets > 0) sets--
            '(' -> if (sets == 0) groups++
            ')' -> if (sets == 0 && groups > 0) groups--
            '|' -> if (sets == 0 && groups == 0) {
                parts += pattern.substring(start, i)
                start = i + 1
            }
        }
        i++
    }
    parts += pattern.substring(start)
    // Not splitting is always safe, so don't if that would break something this doesn't understand.
    return if (parts.all { patternError(it, ignoreCase = true) == null }) parts else listOf(pattern)
}

/**
 * The pattern that looks for any of [keywords]. Blank ones are left out: they would mean “or nothing at
 * all”, which matches every notification.
 */
fun joinKeywords(keywords: List<String>): String =
    keywords.flatMap(::splitKeywords).filter { it.isNotBlank() }.joinToString("|")

/** The [patternError] of each of [keywords], checked one by one so that each error shows on its own box. */
fun keywordErrors(keywords: List<String>, ignoreCase: Boolean): List<String?> {
    val errors = keywords.map { patternError(joinKeywords(listOf(it)), ignoreCase) }
    if (errors.any { it != null }) return errors
    // Rarely, keywords are only wrong together, such as when two of them name a group the same.
    val together = patternError(joinKeywords(keywords), ignoreCase) ?: return errors
    return errors.dropLast(1) + together
}

private val REGEX_SPECIALS = "\\^$.|?*+()[]{}".toSet()

/** Escapes [literal] so it can be used as a regex that matches exactly that text. */
fun escapeRegex(literal: String): String = buildString {
    for (c in literal) {
        if (c in REGEX_SPECIALS) append('\\')
        append(c)
    }
}

private val DIGITS = Regex("\\d+")

/**
 * Like [escapeRegex], but each number in [literal] matches any number, so a pattern made from
 * "3 new messages" also catches "12 new messages", and one made from a code message catches the next code.
 */
fun patternAnyNumber(literal: String): String = literal.split(DIGITS).joinToString("\\d+") { escapeRegex(it) }

/**
 * Starts a rule that matches this notification: same app, exact title, and text containing its first
 * line, with numbers allowed to change. The user can generalise it further before saving.
 */
fun ruleFrom(n: NotificationInfo) = Rule(
    packageName = n.packageName,
    titlePattern = if (n.title.isNotBlank()) "^${patternAnyNumber(n.title)}$" else "",
    textPattern = if (n.text.isNotBlank()) patternAnyNumber(n.text.lineSequence().first()) else "",
)

/** [text] on one line and cut short if it's long, to show the user which notification is meant. */
fun excerpt(text: String, maxLength: Int = 100): String {
    val line = text.trim().replace(Regex("\\s+"), " ")
    if (line.length <= maxLength) return line
    // Don't cut an emoji in half.
    return line.take(maxLength).dropLastWhile { it.isHighSurrogate() }.trimEnd() + "…"
}

/** A snapshot of a notification's matchable content. */
data class NotificationInfo(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
    /** Set when this notification was dismissed by a rule. */
    val ruleId: String? = null,
    /** That rule's [Rule.summary] at the time, so it can still be shown once the rule is deleted. */
    val ruleName: String? = null,
)
