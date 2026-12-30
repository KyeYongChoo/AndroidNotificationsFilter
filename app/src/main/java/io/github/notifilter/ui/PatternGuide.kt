package io.github.notifilter.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.notifilter.PatternLesson
import io.github.notifilter.Rule
import io.github.notifilter.joinKeywords
import io.github.notifilter.keywordErrors
import io.github.notifilter.patternLessons
import io.github.notifilter.splitKeywords
import java.util.regex.Pattern

/** Teaches the patterns used in a rule's keyword boxes, by example and with a box to experiment in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PatternGuide(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("How to write patterns") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "To hide notifications that contain a word, just type that word. Most rules need nothing more. " +
                    "The rest of this page is for when you want to be more exact, using patterns, also called " +
                    "regular expressions or regex.",
                style = MaterialTheme.typography.bodyMedium,
            )
            TryIt()
            patternLessons.forEach { Lesson(it) }
        }
    }
}

@Composable
private fun TryIt() {
    var keywords by rememberSaveable { mutableStateOf(listOf("sale")) }
    var sample by rememberSaveable { mutableStateOf("Big SALE today") }
    val pattern = remember(keywords) { joinKeywords(keywords) }
    val errors = remember(keywords) { keywordErrors(keywords, ignoreCase = true) }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Try it", style = MaterialTheme.typography.titleMedium)
            KeywordFields("Keyword or pattern", keywords, errors, help = null, placeholder = "Anything") { keywords = it }
            OutlinedTextField(
                value = sample,
                onValueChange = { sample = it },
                label = { Text("Notification text") },
                modifier = Modifier.fillMaxWidth(),
            )
            if (errors.all { it == null }) {
                val matches = remember(pattern, sample) {
                    pattern.isBlank() || Pattern.compile(pattern, Rule().flags).matcher(sample).find()
                }
                Verdict(if (matches) "It matches" else "It doesn’t match", matches)
            }
        }
    }
}

@Composable
private fun Lesson(lesson: PatternLesson) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(lesson.heading, style = MaterialTheme.typography.titleMedium)
            Text(lesson.explanation, style = MaterialTheme.typography.bodyMedium)
            val keywords = remember(lesson) { splitKeywords(lesson.pattern) }
            if (keywords.size > 1) {
                SameAsSeparateBoxes(lesson.pattern, keywords)
            } else {
                PatternText(lesson.pattern, Modifier.padding(vertical = 4.dp))
            }
            lesson.matches.forEach { Verdict(it, matches = true) }
            lesson.misses.forEach { Verdict(it, matches = false) }
        }
    }
}

/** Shows that typing [pattern] in one box does the same as giving each of its [keywords] a box, as the editor does. */
@Composable
private fun SameAsSeparateBoxes(pattern: String, keywords: List<String>) {
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ExampleBox(pattern)
        Text("is the same as", style = MaterialTheme.typography.bodyMedium)
        keywords.forEachIndexed { index, keyword ->
            if (index > 0) Text("or", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
            ExampleBox(keyword)
        }
    }
}

/** Looks like one of the editor's boxes, but can't be typed in. */
@Composable
private fun ExampleBox(pattern: String) {
    PatternText(
        pattern,
        Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, OutlinedTextFieldDefaults.shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun PatternText(pattern: String, modifier: Modifier) {
    Text(
        pattern,
        modifier,
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium,
        fontFamily = FontFamily.Monospace,
    )
}

@Composable
private fun Verdict(text: String, matches: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (matches) Icons.Default.Check else Icons.Default.Close,
            if (matches) "Matches" else "Doesn’t match",
            Modifier.size(20.dp),
            tint = if (matches) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
