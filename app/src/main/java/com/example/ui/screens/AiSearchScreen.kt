package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.ui.SearchUiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorStateCard
import com.example.ui.components.ShimmerBox
import com.example.ui.theme.StoreAccent
import com.example.ui.theme.StorePrimary
import com.example.ui.theme.StoreSecondary

@Composable
fun AiSearchScreen(
    initialQuery: String,
    searchState: SearchUiState,
    onSearch: (String) -> Unit,
    onVoiceSearch: () -> Unit,
    onAppClick: (String) -> Unit,
    onBack: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf(initialQuery) }

    LaunchedEffect(initialQuery) {
        if (initialQuery.isNotBlank() && initialQuery != query) {
            query = initialQuery
            onSearch(initialQuery)
        }
    }

    val samplePrompts = listOf(
        "offline cricket game",
        "বাংলা টাইপিং অ্যাপ",
        "kom mb photo editor",
        "educational app for kids"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text("Search in English, Bangla, or Banglish…")
                },
                singleLine = true,
                shape = RoundedCornerShape(22.dp),
                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = StorePrimary) },
                trailingIcon = {
                    Row {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                            }
                        }
                        IconButton(onClick = onVoiceSearch) {
                            Icon(Icons.Rounded.Mic, contentDescription = "Voice search", tint = StoreSecondary)
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_search_input")
            )
            Button(
                onClick = { onSearch(query) },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.height(52.dp).testTag("ai_search_submit")
            ) {
                Icon(Icons.Rounded.Search, contentDescription = "Search")
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(samplePrompts) { prompt ->
                AssistChip(
                    onClick = {
                        query = prompt
                        onSearch(prompt)
                    },
                    label = { Text(prompt) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        when (searchState) {
            is SearchUiState.Idle -> {
                Column(modifier = Modifier.padding(20.dp)) {
                    EmptyStateCard(
                        icon = Icons.Rounded.AutoAwesome,
                        title = "Smart Search",
                        subtitle = "Search in English, Bangla, or Banglish."
                    )
                }
            }

            is SearchUiState.Searching -> {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    repeat(4) {
                        ShimmerBox(modifier = Modifier.fillMaxWidth().height(88.dp), shape = RoundedCornerShape(20.dp))
                    }
                }
            }

            is SearchUiState.Error -> {
                Column(modifier = Modifier.padding(20.dp)) {
                    ErrorStateCard(message = searchState.message, onRetry = { onSearch(query) })
                }
            }

            is SearchUiState.Results -> {
                val res = searchState.result
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (res.fallbackReason != null) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StoreAccent.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = res.fallbackReason,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    } else if (res.usedAi) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = StorePrimary.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = StorePrimary, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Matched by ROX AI",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = StorePrimary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }

                    if (res.matches.isEmpty()) {
                        item {
                            EmptyStateCard(
                                icon = Icons.Rounded.SearchOff,
                                title = "No matching published apps",
                                subtitle = "Only published apps appear in search. Try different keywords."
                            )
                        }
                    } else {
                        items(res.matches, key = { it.app.id }) { match ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                AppRankedRowCard(
                                    rank = null,
                                    app = match.app,
                                    onClick = { onAppClick(match.app.id) }
                                )
                                Text(
                                    text = match.reason,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StoreSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
