package io.github.notifilter

import org.junit.Assert.assertEquals
import org.junit.Test

class PatternLessonsTest {
    @Test
    fun samplesBehaveAsTheGuideSays() {
        for (lesson in patternLessons) {
            val rule = Rule(textPattern = lesson.pattern).compileOrNull()!!
            for ((samples, expected) in listOf(lesson.matches to true, lesson.misses to false)) {
                for (text in samples) {
                    val n = NotificationInfo("k", "com.shop", "Shop", title = "", text = text, postTime = 0)
                    assertEquals("${lesson.pattern} on \"$text\"", expected, rule.matches(n))
                }
            }
        }
    }
}
