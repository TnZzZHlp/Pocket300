package com.yamibo.pocket300.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.yamibo.pocket300.R

private val searchTermSeparator = Regex("\\s+")
private val searchTermSeparatorMatchesUnicodeSpace = searchTermSeparator.matches("\u00A0")
private val searchTermSeparatorMatchesNextLine = searchTermSeparator.matches("\u0085")

@Composable
internal fun LocalSearchField(
    query: String,
    label: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    autoFocus: Boolean = true,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(autoFocus) {
        if (autoFocus) focusRequester.requestFocus()
    }

    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .focusRequester(focusRequester),
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        Icons.Rounded.Clear,
                        contentDescription = stringResource(R.string.search_clear),
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
        singleLine = true,
    )
}

internal fun matchesLocalSearch(query: String, vararg values: String): Boolean {
    var start = 0
    var end = query.length
    while (start < end && query[start].isWhitespace()) start++
    if (start == end) return true
    if (values.isEmpty()) return false
    while (query[end - 1].isWhitespace()) end--

    while (start < end) {
        if (query[start].isSearchTermSeparator()) {
            start++
            continue
        }
        var termEnd = start + 1
        while (termEnd < end && !query[termEnd].isSearchTermSeparator()) termEnd++
        val length = termEnd - start
        if (values.none { it.containsSearchTerm(query, start, length) }) return false
        start = termEnd + 1
    }
    return true
}

internal fun parseLocalSearchTerms(query: String): List<String> =
    query.trim().takeIf(String::isNotEmpty)?.split(searchTermSeparator).orEmpty()

internal fun matchesLocalSearchTerms(terms: List<String>, vararg values: String): Boolean =
    terms.all { term -> values.any { value -> value.contains(term, ignoreCase = true) } }

private fun Char.isSearchTermSeparator(): Boolean = when (this) {
    ' ', in '\t'..'\r' -> true
    '\u0085' -> searchTermSeparatorMatchesNextLine
    else -> searchTermSeparatorMatchesUnicodeSpace && Character.isSpaceChar(this)
}

private fun String.containsSearchTerm(query: String, start: Int, termLength: Int): Boolean {
    val lastOffset = length - termLength
    for (offset in 0..lastOffset) {
        if (regionMatches(offset, query, start, termLength, ignoreCase = true)) return true
    }
    return false
}
