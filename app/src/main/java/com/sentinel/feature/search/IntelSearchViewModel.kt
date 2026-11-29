package com.sentinel.feature.search

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sentinel.core.database.fts.IntelIndexDao
import com.sentinel.core.database.fts.IntelRecordEntity
import com.sentinel.core.intake.MultimodalExtractor
import com.sentinel.data.network.LiveIntelFinding
import com.sentinel.data.network.LiveOsintProbeEngine
import com.sentinel.domain.usecase.ResolveSearchIntentUseCase
import com.sentinel.domain.usecase.ResolvedSearchTarget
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
    private val targetsFlow = MutableStateFlow<List<ResolvedSearchTarget>>(emptyList())
    private val mediaMetaFlow = MutableStateFlow<Map<String, String>>(emptyMap())
    private val liveFindingsFlow = MutableStateFlow<List<LiveIntelFinding>>(emptyList())
    private var activeJob: Job? = null

    private val localMatchesFlow = queryFlow
        .debounce(200L)
        .flatMapLatest { raw ->
            val plan = resolveIntent(raw)
            if (plan.ftsKeywords.isEmpty()) flowOf(emptyList())
            else {
                val fts = plan.ftsKeywords.joinToString(" OR ") { "${it.replace("\"", "")}*" }
                intelIndexDao.searchByFts(fts).catch { emit(emptyList()) }
            }
        }

    val uiState: StateFlow<IntelSearchUiModel> = combine(
        queryFlow, isProbingFlow, targetsFlow, mediaMetaFlow, liveFindingsFlow, localMatchesFlow,
    ) { values ->
        val query = values[0] as String
        val probing = values[1] as Boolean
        val targets = values[2] as List<ResolvedSearchTarget>
        val meta = values[3] as Map<String, String>
        val live = values[4] as List<LiveIntelFinding>
        val local = values[5] as List<IntelRecordEntity>

        val merged = buildList {
            addAll(live)
            local.forEach { rec ->
                add(
                    LiveIntelFinding(
                        id = "local_${rec.id}",
                        sourcePlatform = "Indexed Memory (${rec.sourceKind})",
                        category = "Prior Intelligence",
                        summary = rec.extractedContent.take(160),
                        profileOrPivotUrl = "",
                    ),
                )
            }
        }

        val summary = if (targets.isEmpty() && meta.isEmpty()) null else {
            val names = targets.joinToString { "${it.displayLabel} (${it.kind.name.lowercase()})" }
            if (probing) "Probing targets: $names…" else "Detected $names · ${merged.size} total intelligence results."
        }

        IntelSearchUiModel(
            query = query,
            isProbing = probing,
            resolvedTargets = targets.toImmutableList(),
            extractedMediaMetadata = meta.toImmutableMap(),
            synthesizedSummary = summary,
            liveFindings = merged.toImmutableList(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = IntelSearchUiModel("", false, persistentListOf(), persistentMapOf(), null, persistentListOf()),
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
                isProbingFlow.value = false
            }
            is IntelSearchAction.ImageSelected -> processImage(action.uri)
            is IntelSearchAction.MediaFileSelected -> processMedia(action.uri)
        }
    }

    private fun runSearch(raw: String) {
        val plan = resolveIntent(raw)
        targetsFlow.value = plan.targets
        if (plan.targets.isEmpty()) return
        activeJob?.cancel()
        liveFindingsFlow.value = emptyList()
        isProbingFlow.value = true

        activeJob = viewModelScope.launch {
            try {
                intelIndexDao.insertRecord(
                    IntelRecordEntity(
                        id = UUID.randomUUID().toString(),
                        primaryIdentifier = plan.targets.first().displayLabel,
                        sourceKind = "QUERY",
                        extractedContent = raw,
                        metadataSummary = plan.targets.joinToString { it.normalizedValue },
                        createdAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                probeEngine.streamFindings(plan.targets).collect { hit ->
                    liveFindingsFlow.value = liveFindingsFlow.value + hit
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                isProbingFlow.value = false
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
                    runSearch(res.extractedText)
                }
            } finally {
                isProbingFlow.value = false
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
