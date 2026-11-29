package com.sentinel.feature.search

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.core.database.fts.IntelIndexDao
import com.sentinel.core.database.fts.IntelRecordEntity
import com.sentinel.core.intake.MultimodalExtractor
import com.sentinel.data.network.Confidence
import com.sentinel.data.network.LiveIntelFinding
import com.sentinel.data.network.LiveOsintProbeEngine
import com.sentinel.domain.usecase.ResolveSearchIntentUseCase
import com.sentinel.domain.usecase.ResolvedSearchTarget
import com.sentinel.domain.usecase.TargetKind
import com.sentinel.feature.search.ui.IntelSearchAction
import com.sentinel.feature.search.ui.IntelSearchUiModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

private val COMMON_SITES = setOf(
    "github.com", "gitlab.com", "twitter.com", "x.com", "linkedin.com", "facebook.com", "instagram.com",
    "youtube.com", "reddit.com", "gravatar.com", "keybase.io", "t.me", "medium.com", "dev.to", "google.com",
    "ycombinator.com", "archive.org", "shodan.io", "wikipedia.org",
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class IntelSearchViewModel @Inject constructor(
    private val resolveIntent: ResolveSearchIntentUseCase,
    private val probeEngine: LiveOsintProbeEngine,
    private val multimodalExtractor: MultimodalExtractor,
    private val intelIndexDao: IntelIndexDao,
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val isProbingFlow = MutableStateFlow(false)
    private val hasSearchedFlow = MutableStateFlow(false)
    private val targetsFlow = MutableStateFlow<List<ResolvedSearchTarget>>(emptyList())
    private val mediaMetaFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val liveFindingsFlow = MutableStateFlow<List<LiveIntelFinding>>(emptyList())
    private var activeJob: Job? = null

    private val localMatchesFlow = queryFlow
        .debounce(200L)
        .flatMapLatest { raw ->
            val plan = resolveIntent(raw)
            val tokens = plan.ftsKeywords
                .map { kw -> kw.filter { it.isLetterOrDigit() } }
                .filter { it.length >= 3 }
                .distinct()
            if (tokens.isEmpty()) flowOf(emptyList())
            else intelIndexDao.searchByFts(tokens.joinToString(" OR ") { "$it*" })
                .catch { emit(emptyList()) }
        }

    private val recentFlow = intelIndexDao.recentQueries().catch { emit(emptyList()) }

    @Suppress("UNCHECKED_CAST")
    val uiState: StateFlow<IntelSearchUiModel> = combine(
        queryFlow, isProbingFlow, hasSearchedFlow, targetsFlow, mediaMetaFlow,
        liveFindingsFlow, localMatchesFlow, recentFlow,
    ) { values ->
        val query = values[0] as String
        val probing = values[1] as Boolean
        val searched = values[2] as Boolean
        val targets = values[3] as List<ResolvedSearchTarget>
        val meta = values[4] as Map<String, String>
        val live = values[5] as List<LiveIntelFinding>
        val local = values[6] as List<IntelRecordEntity>
        val recent = values[7] as List<IntelRecordEntity>

        val history = local.mapNotNull { rec ->
            if (live.any { "f_${it.id}" == rec.id }) return@mapNotNull null
            val (platform, url) = rec.metadataSummary.split('|', limit = 2).let {
                it.first() to it.getOrElse(1) { "" }
            }
            LiveIntelFinding(
                id = "local_${rec.id}",
                sourcePlatform = platform,
                category = "History",
                summary = rec.primaryIdentifier,
                profileOrPivotUrl = url,
                confidence = Confidence.LIKELY,
                details = if (rec.extractedContent.isBlank()) emptyMap() else mapOf("Saved" to rec.extractedContent.take(200)),
            )
        }
        val merged = (live + history).distinctBy { it.id }.sortedBy { it.confidence.ordinal }

        val known = targets.map { it.normalizedValue.lowercase() }.toSet()
        val detailText = live.filter { it.confidence != Confidence.UNVERIFIED }
            .joinToString("\n") { f -> f.details.values.joinToString("\n") }
        val fromDetails = resolveIntent(detailText).targets
            .filter { it.kind == TargetKind.USERNAME || it.kind == TargetKind.EMAIL || it.kind == TargetKind.DOMAIN }
            .filter { it.kind != TargetKind.DOMAIN || it.normalizedValue !in COMMON_SITES }
            .map { it.displayLabel }
        val fromEmails = targets.filter { it.kind == TargetKind.EMAIL }
            .map { it.normalizedValue.substringBefore('@') }
            .filter { it.length >= 3 && it.all { c -> c.isLetterOrDigit() || c == '_' } }
            .map { "@$it" }
        val pivots = (fromEmails + fromDetails)
            .filter { it.removePrefix("@").lowercase() !in known && it.lowercase() !in known }
            .distinct()
            .take(8)

        val summary = if (targets.isEmpty() && meta.isEmpty()) null else {
            val verified = merged.count { it.category != "History" && it.confidence == Confidence.VERIFIED }
            val likely = merged.count { it.category != "History" && it.confidence == Confidence.LIKELY }
            val manual = merged.count { it.confidence == Confidence.UNVERIFIED }
            val names = targets.joinToString { "${it.displayLabel} (${it.kind.name.lowercase().replace('_', ' ')})" }
            if (probing) "Checking sources for $names…"
            else "$names: $verified verified, $likely likely, $manual to check manually."
        }

        IntelSearchUiModel(
            query = query,
            isProbing = probing,
            hasSearched = searched,
            resolvedTargets = targets.toImmutableList(),
            extractedMediaMetadata = meta.toImmutableMap(),
            synthesizedSummary = summary,
            liveFindings = merged.toImmutableList(),
            recentQueries = recent.map { it.extractedContent }.distinct().toImmutableList(),
            suggestedPivots = pivots.toImmutableList(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IntelSearchUiModel(
            "", false, false, persistentListOf(), persistentMapOf(), null, persistentListOf(), persistentListOf(),
            persistentListOf(),
        ),
    )

    fun onAction(action: IntelSearchAction) {
        when (action) {
            is IntelSearchAction.QueryChanged -> {
                queryFlow.value = action.value
                targetsFlow.value = resolveIntent(action.value).targets
            }
            IntelSearchAction.ExecuteSearch -> runSearch(queryFlow.value)
            IntelSearchAction.ClearQuery -> {
                activeJob?.cancel()
                queryFlow.value = ""
                targetsFlow.value = emptyList()
                mediaMetaFlow.value = emptyMap()
                liveFindingsFlow.value = emptyList()
                hasSearchedFlow.value = false
                isProbingFlow.value = false
            }
            IntelSearchAction.ClearHistory -> viewModelScope.launch { safely { intelIndexDao.clearAll() } }
            is IntelSearchAction.ImageSelected -> processImage(action.uri)
            is IntelSearchAction.MediaFileSelected -> processMedia(action.uri)
        }
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // storage errors must never crash a search
        }
    }

    private fun runSearch(raw: String) {
        val plan = resolveIntent(raw)
        targetsFlow.value = plan.targets
        if (plan.targets.isEmpty()) return
        activeJob?.cancel()
        liveFindingsFlow.value = emptyList()
        hasSearchedFlow.value = true
        isProbingFlow.value = true

        activeJob = viewModelScope.launch {
            val self = coroutineContext[Job]
            try {
                safely {
                    intelIndexDao.insertRecord(
                        IntelRecordEntity(
                            id = UUID.nameUUIDFromBytes(raw.trim().lowercase().toByteArray()).toString(),
                            primaryIdentifier = plan.targets.first().displayLabel,
                            sourceKind = "QUERY",
                            extractedContent = raw.trim(),
                            metadataSummary = plan.targets.joinToString { it.normalizedValue },
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                }
                probeEngine.streamFindings(plan.targets).collect { hit ->
                    liveFindingsFlow.value = liveFindingsFlow.value + hit
                    if (hit.confidence != Confidence.UNVERIFIED) {
                        safely {
                            intelIndexDao.insertRecord(
                                IntelRecordEntity(
                                    id = "f_${hit.id}",
                                    primaryIdentifier = hit.summary,
                                    sourceKind = "FINDING",
                                    extractedContent = hit.details.entries.joinToString("; ") { "${it.key}: ${it.value}" },
                                    metadataSummary = "${hit.sourcePlatform}|${hit.profileOrPivotUrl}",
                                    createdAtEpochMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                    }
                }
            } finally {
                if (activeJob === self) isProbingFlow.value = false
            }
        }
    }

    private fun processImage(uri: Uri) {
        viewModelScope.launch {
            isProbingFlow.value = true
            try {
                val res = multimodalExtractor.extractFromImage(uri)
                mediaMetaFlow.value = res.metadataMap
                if (res.extractedText.isNotBlank()) {
                    queryFlow.value = res.extractedText
                    val plan = resolveIntent(res.extractedText)
                    targetsFlow.value = plan.targets
                    val actionable = plan.targets.any {
                        it.kind != TargetKind.FREE_QUESTION && it.kind != TargetKind.PERSON_NAME
                    }
                    if (actionable) runSearch(res.extractedText)
                }
            } finally {
                if (activeJob?.isActive != true) isProbingFlow.value = false
            }
        }
    }

    private fun processMedia(uri: Uri) {
        viewModelScope.launch {
            isProbingFlow.value = true
            try {
                val res = multimodalExtractor.extractFromAudioOrVideo(uri)
                mediaMetaFlow.value = res.metadataMap
            } finally {
                isProbingFlow.value = false
            }
        }
    }
}
