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
        "Any one digit",
        "\\d stands for a single digit, from 0 to 9.",
        "Only \\d left",
        matches = listOf("Only 5 left"),
        misses = listOf("Only 50 left"),
    ),
    PatternLesson(
        "Any number",
        "With a + after it, \\d+ stands for a whole number, whether it has one digit or many. This is usually the " +
            "one you want.",
        "Only \\d+ left",
        matches = listOf("Only 5 left", "Only 50 left"),
        misses = listOf("Only a few left"),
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
        "Blocking “off” to stop ads would also hide “Your coffee is ready”, because “off” is inside “coffee”. To " +
            "find it only as a word by itself, type \\b just before and just after it.",
        "\\boff\\b",
        matches = listOf("Get $5 off today", "Shoes half off!"),
        misses = listOf("Your coffee is ready"),
    ),
    PatternLesson(
        "Finding a price like $5",
        "Typing $5 by itself won’t find it, because $ has a special job in patterns. Type \\ just before it to look " +
            "for the symbol itself. The same goes for these: . ? * + | ^ $ \\ ( ) [ ] { }.",
        "\\$5",
        matches = listOf("Only $5 today"),
        misses = listOf("Only 5 left"),
    ),
)
