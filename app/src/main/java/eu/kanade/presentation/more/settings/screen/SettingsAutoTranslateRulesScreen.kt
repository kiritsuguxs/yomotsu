package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.novelsource.NovelSource
import eu.kanade.tachiyomi.source.INovelSource
import eu.kanade.translation.AutoTranslateDownloadPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private enum class RuleFilter { ALL, CUSTOM, WORKS, SOURCES }

private data class AutoTranslateEntryRow(
    val id: Long,
    val title: String,
    val subtitle: String,
    val isWork: Boolean,
)

object SettingsAutoTranslateRulesScreen : Screen() {
    @Suppress("unused")
    private fun readResolve(): Any = SettingsAutoTranslateRulesScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val preferences = remember { Injekt.get<TranslationPreferences>() }
        val getLibraryManga = remember { Injekt.get<GetLibraryManga>() }
        val sourceManager = remember { Injekt.get<SourceManager>() }

        var workRows by remember { mutableStateOf<List<AutoTranslateEntryRow>>(emptyList()) }
        var sourceRows by remember { mutableStateOf<List<AutoTranslateEntryRow>>(emptyList()) }
        val workRules = remember { mutableStateMapOf<Long, Int>() }
        val sourceRules = remember { mutableStateMapOf<Long, Int>() }
        var query by remember { mutableStateOf("") }
        var filter by remember { mutableStateOf(RuleFilter.ALL) }

        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) {
                val works = getLibraryManga.await()
                    .distinctBy { it.manga.id }
                    .filter { item ->
                        val source = sourceManager.get(item.manga.source)
                        source !is AnimeSource && source !is INovelSource && source !is NovelSource
                    }
                    .sortedBy { it.manga.title.lowercase() }
                    .map { item ->
                        val sourceName = sourceManager.getOrStub(item.manga.source).name
                        AutoTranslateEntryRow(
                            id = item.manga.id,
                            title = item.manga.title,
                            subtitle = sourceName,
                            isWork = true,
                        )
                    }
                val sources = sourceManager.getOnlineSources()
                    .filter { source ->
                        source !is AnimeSource && source !is INovelSource && source !is NovelSource
                    }
                    .sortedBy { it.name.lowercase() }
                    .map { source ->
                        AutoTranslateEntryRow(
                            id = source.id,
                            title = source.name,
                            subtitle = source.lang.uppercase(),
                            isWork = false,
                        )
                    }
                val wMap = works.associate { it.id to preferences.autoTranslateMangaRule(it.id).get() }
                val sMap = sources.associate { it.id to preferences.autoTranslateSourceRule(it.id).get() }
                withContext(Dispatchers.Main) {
                    workRows = works
                    sourceRows = sources
                    workRules.clear()
                    workRules.putAll(wMap)
                    sourceRules.clear()
                    sourceRules.putAll(sMap)
                }
            }
        }

        val term = query.trim()
        val filteredWorks = remember(workRows, workRules.toMap(), term, filter) {
            if (filter == RuleFilter.SOURCES) {
                emptyList()
            } else {
                workRows.filter { row ->
                    (term.isEmpty() || row.title.contains(term, ignoreCase = true) || row.subtitle.contains(term, ignoreCase = true)) &&
                        (filter != RuleFilter.CUSTOM || (workRules[row.id] ?: AutoTranslateDownloadPolicy.RULE_GLOBAL) != AutoTranslateDownloadPolicy.RULE_GLOBAL)
                }
            }
        }
        val filteredSources = remember(sourceRows, sourceRules.toMap(), term, filter) {
            if (filter == RuleFilter.WORKS) {
                emptyList()
            } else {
                sourceRows.filter { row ->
                    (term.isEmpty() || row.title.contains(term, ignoreCase = true) || row.subtitle.contains(term, ignoreCase = true)) &&
                        (filter != RuleFilter.CUSTOM || (sourceRules[row.id] ?: AutoTranslateDownloadPolicy.RULE_GLOBAL) != AutoTranslateDownloadPolicy.RULE_GLOBAL)
                }
            }
        }

        Scaffold(
            glassHeader = true,
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(ATMR.strings.auto_translate_rules_title),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = contentPadding.calculateTopPadding() + 12.dp,
                    bottom = contentPadding.calculateBottomPadding() + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "rules_info") {
                    Text(
                        text = stringResource(ATMR.strings.auto_translate_rules_info),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item(key = "rules_search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(MR.strings.action_search)) },
                    )
                }
                item(key = "rules_filters") {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = filter == RuleFilter.ALL,
                            onClick = { filter = RuleFilter.ALL },
                            label = { Text(stringResource(ATMR.strings.auto_translate_rules_filter_all)) },
                        )
                        FilterChip(
                            selected = filter == RuleFilter.CUSTOM,
                            onClick = { filter = RuleFilter.CUSTOM },
                            label = { Text(stringResource(ATMR.strings.auto_translate_rules_filter_custom)) },
                        )
                        FilterChip(
                            selected = filter == RuleFilter.WORKS,
                            onClick = { filter = RuleFilter.WORKS },
                            label = { Text(stringResource(ATMR.strings.auto_translate_rules_filter_works)) },
                        )
                        FilterChip(
                            selected = filter == RuleFilter.SOURCES,
                            onClick = { filter = RuleFilter.SOURCES },
                            label = { Text(stringResource(ATMR.strings.auto_translate_rules_filter_sources)) },
                        )
                    }
                }

                if (filteredWorks.isEmpty() && filteredSources.isEmpty()) {
                    item(key = "rules_empty") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(ATMR.strings.auto_translate_rules_empty),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    if (filteredWorks.isNotEmpty()) {
                        item(key = "works_header") {
                            Text(
                                text = stringResource(ATMR.strings.auto_translate_rules_works_header),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        items(filteredWorks, key = { "work_${it.id}" }) { row ->
                            RuleSelectorCard(
                                row = row,
                                selectedRule = workRules[row.id] ?: AutoTranslateDownloadPolicy.RULE_GLOBAL,
                                onSelectRule = { rule ->
                                    workRules[row.id] = rule
                                    preferences.autoTranslateMangaRule(row.id).set(rule)
                                },
                            )
                        }
                    }

                    if (filteredSources.isNotEmpty()) {
                        item(key = "sources_header") {
                            Text(
                                text = stringResource(ATMR.strings.auto_translate_rules_sources_header),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        items(filteredSources, key = { "source_${it.id}" }) { row ->
                            RuleSelectorCard(
                                row = row,
                                selectedRule = sourceRules[row.id] ?: AutoTranslateDownloadPolicy.RULE_GLOBAL,
                                onSelectRule = { rule ->
                                    sourceRules[row.id] = rule
                                    preferences.autoTranslateSourceRule(row.id).set(rule)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleSelectorCard(
    row: AutoTranslateEntryRow,
    selectedRule: Int,
    onSelectRule: (Int) -> Unit,
) {
    val options = listOf(
        AutoTranslateDownloadPolicy.RULE_GLOBAL to stringResource(ATMR.strings.auto_translate_rule_global),
        AutoTranslateDownloadPolicy.RULE_ALWAYS to stringResource(ATMR.strings.auto_translate_rule_always),
        AutoTranslateDownloadPolicy.RULE_NEVER to stringResource(ATMR.strings.auto_translate_rule_never),
    )
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = row.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (ruleValue, label) ->
                    SegmentedButton(
                        selected = selectedRule == ruleValue,
                        onClick = { onSelectRule(ruleValue) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                    ) {
                        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
