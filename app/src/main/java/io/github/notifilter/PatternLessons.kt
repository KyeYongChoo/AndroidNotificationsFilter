package io.github.notifilter

/**
 * One lesson of the pattern guide: a [pattern], and sample notification text it does ([matches]) and
 * doesn't ([misses]) match. The samples are checked against the real matcher by PatternLessonsTest.
 */
class PatternLesson(
    val heading: String,
    val explanation: String,
    val pattern: String,
    val matches: List<String>,
    val misses: List<String>,
)

/** Simplest first, so readers can stop as soon as they know enough. */
val patternLessons = listOf(
    PatternLesson(
        "Keywords",
        "Most rules only need a word or phrase. It can appear anywhere, even inside a longer word, and " +
            "capital letters don’t matter.",
        "sale",
        matches = listOf("Big SALE today", "Wholesale prices"),
        misses = listOf("New arrivals"),
    ),
    PatternLesson(
        "Any of several keywords",
        "Tap Add another keyword to get a box for each one. A notification only needs to contain one of them. " +
            "You can also type them all in one box with | between them, which means “or”.",
        "sale|promo",
        matches = listOf("Big SALE today", "Your promo code"),
        misses = listOf("Your receipt"),
    ),
    PatternLesson(
        "Any number",
        "\\d+ stands for a number of any length.",
        "\\d+% off",
        matches = listOf("Get 5% off", "Now 50% off everything"),
        misses = listOf("Half price today"),
    ),
    PatternLesson(
        "Anything in between",
        ".* stands for any text at all, or none.",
        "order.*shipped",
        matches = listOf("Order 1234 has shipped"),
        misses = listOf("Order 1234 is delayed"),
    ),
    PatternLesson(
        "Starts with, ends with",
        "^ marks the start and $ marks the end. Use both to match the whole thing and nothing more.",
        "^Backup complete$",
        matches = listOf("Backup complete"),
        misses = listOf("Backup complete: 3 files", "Photo backup complete"),
    ),
    PatternLesson(
        "Whole words only",
        "\\b marks the edge of a word, so a short word isn’t found inside a longer one.",
        "\\bad\\b",
        matches = listOf("Ad: new shoes"),
        misses = listOf("Download finished"),
    ),
    PatternLesson(
        "Finding symbols like $ and ?",
        "Some symbols do a special job in patterns: . ? * + | ^ $ \\ ( ) [ ] { }. To look for the symbol itself, " +
            "type \\ just before it. So to find $5, type \\$5.",
        "\\$5",
        matches = listOf("Only $5 today"),
        misses = listOf("Only 5 left"),
    ),
)
