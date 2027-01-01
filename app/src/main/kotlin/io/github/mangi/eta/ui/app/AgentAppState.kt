package io.github.mangi.eta.ui.app

import io.github.mangi.eta.agent.model.AgentContextSnapshot

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.device.AgentFileReferenceGateway
import io.github.mangi.eta.agent.device.RootAccess
import io.github.mangi.eta.agent.model.AgentComposerDirectives
import io.github.mangi.eta.agent.model.AgentComposerMessageCodec
import io.github.mangi.eta.agent.model.AgentContextReference
import io.github.mangi.eta.agent.model.AgentExplicitSkillInvocation
import io.github.mangi.eta.agent.media.AgentImageCodec
import io.github.mangi.eta.agent.model.AgentFileReference
import io.github.mangi.eta.agent.model.AgentFileReferenceKind
import io.github.mangi.eta.agent.model.AgentFileReferencePolicy
import io.github.mangi.eta.agent.model.AgentFileReferencePromptCodec
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.agent.model.ConversationTitleGenerator
import io.github.mangi.eta.agent.model.InputPredictionGenerator
import io.github.mangi.eta.agent.roleplay.CharacterProfile
import io.github.mangi.eta.agent.roleplay.RoleplayBinding
import io.github.mangi.eta.agent.roleplay.CharacterMacros
import io.github.mangi.eta.agent.roleplay.CharacterCardCodec
import io.github.mangi.eta.agent.roleplay.RoleplayMessageLink
import io.github.mangi.eta.agent.roleplay.RoleplayMessageState
import io.github.mangi.eta.data.repository.ConversationBranchUnavailable
import io.github.mangi.eta.data.repository.CharacterRepository
import io.github.mangi.eta.agent.runtime.AgentEvent
import io.github.mangi.eta.agent.runtime.GuiControlStatus
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity
import io.github.mangi.eta.agent.runtime.AgentConversationIdentity.archiveConversationId
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.mind.MindPulseCoordinator
import io.github.mangi.eta.agent.runtime.AgentExecutionService
import io.github.mangi.eta.agent.runtime.AgentExternalArchivePayload
import io.github.mangi.eta.agent.runtime.AgentRunArchiveStore
import io.github.mangi.eta.agent.runtime.AgentRunCheckpointStore
import io.github.mangi.eta.agent.runtime.AgentRuntimeClient
import io.github.mangi.eta.agent.runtime.AgentRuntimeResultStore
import io.github.mangi.eta.agent.runtime.AgentRuntimeService
import io.github.mangi.eta.agent.runtime.AgentRuntimeWire
import io.github.mangi.eta.agent.runtime.AgentUiHandoffPayload
import io.github.mangi.eta.agent.scheduler.ScheduledTaskRunContext
import io.github.mangi.eta.data.datastore.SettingsDataStore
import io.github.mangi.eta.data.db.EtaDatabase
import io.github.mangi.eta.data.db.MindProactiveDispatchEntity
import io.github.mangi.eta.data.mind.MindMarkdownStructuredCodec
import io.github.mangi.eta.data.mind.MindSettings
import io.github.mangi.eta.data.mind.MindVaultRepository
import io.github.mangi.eta.data.mind.MindVolume
import io.github.mangi.eta.data.mind.PendingActionProposal
import io.github.mangi.eta.data.mind.ProactiveDispatchStatus
import io.github.mangi.eta.data.model.ScheduledTaskSessionMode
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AndroidAgentLogger
import io.github.mangi.eta.core.safeLogType
import io.github.mangi.eta.core.safeStackTrace
import io.github.mangi.eta.data.model.InputPredictionSettings
import io.github.mangi.eta.data.model.ModelReasoningCapabilities
import io.github.mangi.eta.data.model.ProviderSetting
import io.github.mangi.eta.data.model.Project
import io.github.mangi.eta.data.model.ProjectWorkingDirKind
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.repository.ProjectRepository
import io.github.mangi.eta.data.repository.TokenUsageRepository
import io.github.mangi.eta.ui.model.ProjectSummaryUi
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.repository.EtaBackupRepository
import io.github.mangi.eta.data.repository.EtaBackupSummary
import io.github.mangi.eta.data.repository.EtaFullBackupArchive
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.ui.IncomingShareRequest
import io.github.mangi.eta.ui.model.AgentChatHomeUiState
import io.github.mangi.eta.ui.model.AgentChatMessageUi
import io.github.mangi.eta.ui.model.AgentMessageUi
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.model.AgentModelPickerUiState
import io.github.mangi.eta.ui.model.ComposerCallbacks
import io.github.mangi.eta.ui.model.ComposerUiState
import io.github.mangi.eta.ui.model.ConversationModeUi
import io.github.mangi.eta.ui.model.ConversationPaneUiState
import io.github.mangi.eta.ui.model.ConversationSummaryUi
import io.github.mangi.eta.ui.model.ConversationHistoryLoadState
import io.github.mangi.eta.ui.model.MessageEditUiState
import io.github.mangi.eta.ui.model.MindBriefReaderUi
import io.github.mangi.eta.ui.model.MindBriefSummaryUi
import io.github.mangi.eta.ui.model.PendingFileReferenceUi
import io.github.mangi.eta.ui.model.PendingImageUi
import io.github.mangi.eta.ui.model.ProactiveConversationLeadUi
import io.github.mangi.eta.ui.model.ProactiveDispatchUi
import io.github.mangi.eta.ui.model.ProactiveHomeCallbacks
import io.github.mangi.eta.ui.model.ProactivePendingActionUi
import io.github.mangi.eta.ui.model.QueuedMessageUi
import io.github.mangi.eta.ui.model.QuietDeskFocusOverviewUi
import io.github.mangi.eta.ui.model.SystemNoticeCode
import io.github.mangi.eta.ui.model.SystemNoticeMessageUi
import io.github.mangi.eta.ui.model.ThinkingMessageUi
import io.github.mangi.eta.ui.model.ToolActivityMessageUi
import io.github.mangi.eta.ui.model.UserMessageUi
import io.github.mangi.eta.ui.app.composer.ComposerAutocompleteController
import io.github.mangi.eta.ui.app.composer.ComposerBuiltinCommandIds
import io.github.mangi.eta.ui.app.composer.ComposerDirectCommandIntent
import io.github.mangi.eta.ui.app.composer.ComposerQueryContext
import io.github.mangi.eta.ui.app.composer.ComposerSubmissionResolver
import io.github.mangi.eta.ui.app.composer.ComposerSuggestionRegistry
import io.github.mangi.eta.ui.model.contentMatches
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AgentAppState(
    context: Context,
    private val scope: CoroutineScope,
    initialConversations: AgentConversationStore.Snapshot = AgentConversationStore.load(context),
    private val titleGenerator: ConversationTitleGenerator = ConversationTitleGenerator(),
    private val predictionGenerator: InputPredictionGenerator = InputPredictionGenerator(context.assets),
) {
    private val appContext = context.applicationContext
    private val runMessageProjector = AgentRunMessageProjector()
    private val runStore = AgentRunStore(scope) { runId, event -> applyRunEvent(runId, event) }
    private val pendingConversationDeletes = mutableSetOf<String>()
    private val persistenceLock = Any()
    private var persistenceJob: Job? = null
    // 导入期间暂停保存：旧状态的增量保存会删除刚导入的会话；导入成功后整体重载，失败时数据库已回滚。
    private var persistencePaused = false
    private val runtimeRecoveryInProgress = AtomicBoolean(false)
    private val runtimeRecoveryPending = AtomicBoolean(false)
    @Volatile
    private var conversationPersistence = AgentConversationPersistence(initialConversations)
    private var currentReasoningCapabilities: ModelReasoningCapabilities? = null
    private var currentDraftReasoningCustomized = false
    private var localPrefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var providers: List<ProviderSetting> = emptyList()
    private var defaultModelId: String? = null
    private var defaultProviderId: String? = null
    private var fileAttachmentOwnerVersion = 0L
    private val conversationLoadMutex = Mutex()
    private val conversationContentPins = mutableMapOf<String, Int>()
    private var conversationSelectionJob: Job? = null
    private var conversationSelectionVersion = 0L
    private var historyPageJob: Job? = null
    private var historyPageVersion = 0L
    private var historyPageReleasesEarlier = false
    private var conversationSearchJob: Job? = null
    private var persistedSearchMatches: Set<String> = emptySet()
    private val pendingAutoTitleFallbacks = mutableMapOf<String, String>()
    private val autoTitleAttemptedIds = mutableSetOf<String>()
    private val autoGeneratedTitleIds = mutableSetOf<String>()
    private val manuallyRenamedConversationIds = mutableSetOf<String>()
    private val titleGenerationJobs = mutableMapOf<String, Job>()
    private var predictionSettings: InputPredictionSettings? = null
    private var predictionTarget: String? = null
    private var predictionJob: Job? = null

    private var branchingConversationId by mutableStateOf<String?>(null)
    val isBranchingCurrentConversation: Boolean
        get() = branchingConversationId != null && branchingConversationId == selectedConversationId

    var isLoadingConversation by mutableStateOf(false)
        private set
    var conversationLoadFailed by mutableStateOf(false)
        private set
    var historyLoadState by mutableStateOf(ConversationHistoryLoadState.Idle)
        private set
    val isLoadingEarlierMessages: Boolean get() = historyLoadState == ConversationHistoryLoadState.Loading

    private var selectedConversationId: String? = initialConversations.selectedConversationId
        set(value) {
            if (field != value) predictionJob?.cancel()
            field = value
        }
    /** 刚新建的纯聊天会话还没落库：首次持久化时把它的 id 写进 ChatOnlyConversationStore。 */
    private var pendingChatOnlyConversation = false
    private var conversationsById: Map<String, AgentChatHomeUiState> = initialConversations.conversationsById
    private var conversationTitles: Map<String, String> = initialConversations.titles
    private var conversationUpdatedAt: Map<String, Long> = initialConversations.updatedAt
    private var conversationPinnedIds: Set<String> = initialConversations.pinnedIds
    /** 侧栏会话分类，按 sort_order 升序。 */
    private var conversationCategoryList: List<io.github.mangi.eta.data.db.ConversationCategoryEntity> = emptyList()
    /** 会话 -> 分类；不在表里即未分类。 */
    private var conversationCategoryIds: Map<String, String> = emptyMap()

    // ---- 项目分组 ----
    private var conversationProjectIds: Map<String, String> = initialConversations.projectIds

    var projects by mutableStateOf<List<Project>>(initialConversations.projects)
        private set

    /** 尚未落盘的新建对话所归属的项目 ID。 */
    private var draftProjectId by mutableStateOf<String?>(null)

    private var latestUnreadProactiveDispatches: List<ProactiveDispatchUi> = emptyList()
    private var latestFocusOverview: QuietDeskFocusOverviewUi = QuietDeskFocusOverviewUi()
    private var mindDispatchesById: Map<String, MindProactiveDispatchEntity> = emptyMap()
    private var mindDispatchesByConversationId: Map<String, MindProactiveDispatchEntity> = emptyMap()
    private var busyPendingActionDispatchIds: Set<String> = emptySet()
    private var pendingActionResultMessages: Map<String, String> = emptyMap()
    private var locallyDismissedDispatchIds: Set<String> = emptySet()

    private val proactiveHomeCallbacks = ProactiveHomeCallbacks(
        onOpenDispatch = ::openProactiveDispatch,
        onDismissDispatch = ::dismissProactiveDispatch,
        onMuteDispatchTopic = ::muteProactiveDispatchTopic,
        onApprovePendingAction = ::approveProactivePendingAction,
        onRejectPendingAction = ::rejectProactivePendingAction,
        onLoadBrief = ::loadProactiveBrief,
        onExportBriefToWorkspace = ::exportProactiveBriefToWorkspace,
    )
    private val onOpenProactiveDispatchFromPane: (ProactiveDispatchUi) -> Unit = { item ->
        openProactiveDispatch(item.id)
    }
    private val onDismissProactiveDispatchFromPane: (String) -> Unit = { dispatchId ->
        dismissProactiveDispatch(dispatchId)
    }

    val currentConversationProject: Project?
        get() {
            val projectId = selectedConversationId?.let(conversationProjectIds::get) ?: draftProjectId
            return projectId?.let { id -> projects.firstOrNull { it.id == id } }
        }
    /** 「在分类下新建会话」时暂存，会话真正落库后归入该分类。 */
    private var pendingNewConversationCategoryId: String? = null
    /** 点「分类 + 新建」那一刻已存在的会话 id；只有不在这个集合里的新会话才吃 pending 分类。 */
    private var pendingNewConversationBaseIds: Set<String> = emptySet()

    /** 供壳层（`AgentAppRoot`）注册页面级跳转回调，供 `/` 指令无缝触发。 */
    internal data class ComposerHostBridge(
        val onOpenTerminal: () -> Unit = {},
        val onOpenBrowser: () -> Unit = {},
        val onExportCurrentConversation: () -> Unit = {},
    )

    var composerHostBridge: ComposerHostBridge = ComposerHostBridge()

    var composerUiState by mutableStateOf(ComposerUiState())
        private set

    private val composerController: ComposerAutocompleteController by lazy(LazyThreadSafetyMode.NONE) {
        ComposerAutocompleteController(
            scope = scope,
            registry = ComposerSuggestionRegistry.createDefault(
                appContext = appContext,
                currentProjectProvider = { currentConversationProject },
            ),
            queryContextProvider = ::buildComposerQueryContext,
            onExecuteBuiltinCommand = ::executeComposerBuiltinCommand,
            onStateChanged = { next -> composerUiState = next },
        )
    }

    val composerCallbacks: ComposerCallbacks by lazy(LazyThreadSafetyMode.NONE) {
        composerController.callbacks.copy(
            onPredictionTargetChanged = { conversationId ->
                if (predictionTarget != conversationId) {
                    predictionJob?.cancel()
                    predictionTarget = conversationId
                    val targetLog = conversationId?.take(8)
                    AndroidAgentLogger.info(
                        if (targetLog != null) "input_prediction target set=$targetLog"
                        else "input_prediction target cleared"
                    )
                }
            },
        )
    }

    private val rawHomeState = mutableStateOf(
        decorateWithProactiveState(
            conversationId = selectedConversationId,
            state = selectedConversationId?.let(conversationsById::get)
                ?: emptyChatState(defaultReasoningEffort(null)),
        )
    )

    var homeState: AgentChatHomeUiState
        get() = rawHomeState.value.let { current ->
            val callbacks = composerCallbacks
            val state = composerUiState
            if (current.composerState === state && current.composerCallbacks === callbacks) {
                current
            } else {
                current.copy(
                    composerState = state,
                    composerCallbacks = callbacks,
                )
            }
        }
        private set(value) {
            rawHomeState.value = value
        }

    var modelPickerState by mutableStateOf(AgentModelPickerUiState())
        private set

    var conversationPaneState by mutableStateOf(
        ConversationPaneUiState(
            conversations = emptyList(),
            selectedConversationId = selectedConversationId,
            searchQuery = "",
            onOpenProactiveDispatch = onOpenProactiveDispatchFromPane,
            onDismissProactiveDispatch = onDismissProactiveDispatchFromPane,
        )
    )
        private set

    private fun buildComposerQueryContext(): ComposerQueryContext {
        val convId = selectedConversationId
        val project = currentConversationProject
        return ComposerQueryContext(
            isStreaming = homeState.isStreaming,
            isEditingMessage = homeState.messageEdit != null,
            isRoleplay = homeState.roleplay != null,
            hasMessages = homeState.messages.isNotEmpty() || homeState.hasEarlierMessages,
            canCompactContext = homeState.canCompactContext,
            currentConversationId = convId,
            currentProjectId = project?.id,
            conversations = conversationPaneState.conversations,
            attachedFilePaths = homeState.pendingFileReferences.mapTo(mutableSetOf()) { it.reference.absolutePath },
            workspaceRoot = ComposerSuggestionRegistry.resolveWorkspaceRoot(appContext, project),
        )
    }

    private fun executeComposerBuiltinCommand(commandId: String) {
        when (commandId) {
            ComposerBuiltinCommandIds.COMPACT -> compactCurrentContext()
            ComposerBuiltinCommandIds.STOP -> stopCurrentRun()
            ComposerBuiltinCommandIds.TERMINAL -> composerHostBridge.onOpenTerminal()
            ComposerBuiltinCommandIds.BROWSER -> composerHostBridge.onOpenBrowser()
            ComposerBuiltinCommandIds.EXPORT -> composerHostBridge.onExportCurrentConversation()
        }
    }

    val currentConversationTitle: String?
        get() {
            val state = homeState
            if (state.roleplay == null && state.messages.isEmpty() && !state.hasEarlierMessages) return null
            val id = conversationPaneState.selectedConversationId ?: return null
            return conversationTitles[id]?.takeIf(String::isNotBlank)
        }

    init {
        refreshConversationSummaries()
        reloadConversationCategories()
        observeRuntimeSelection()
        observePredictionSettings()
        observeDefaultReasoningPreferences()
        observeCharacterUpdates()
        observeMindProactiveState()
        observeBackgroundWakeups()
        refreshRuntimeResults()
    }

    private fun observeBackgroundWakeups() {
        scope.launch(Dispatchers.IO) {
            AgentRuntimeService.backgroundWakeupStarted.collect {
                refreshRuntimeResults()
            }
        }
    }

    private fun observePredictionSettings() {
        scope.launch {
            RuntimeConfigRepository.inputPredictionSettingsFlow().distinctUntilChanged().collect { settings ->
                predictionSettings = settings
                if (!settings.enabled) {
                    predictionJob?.cancel()
                    conversationsById = conversationsById.mapValues { (_, state) ->
                        if (state.inputPrediction == null) state else state.copy(inputPrediction = null)
                    }
                    selectedConversationId?.let(conversationsById::get)?.let { homeState = it }
                }
            }
        }
    }

    private fun observeRuntimeSelection() {
        scope.launch(Dispatchers.IO) {
            combine(
                RuntimeConfigRepository.selectedProviderIdFlow(),
                RuntimeConfigRepository.selectedModelIdFlow(),
                ProviderRepository.providersFlow(),
            ) { providerId, modelId, providers ->
                Triple(providerId, modelId, providers)
            }
                .distinctUntilChanged()
                .collectLatest { (providerId, modelId, providers) ->
                    withContext(Dispatchers.Main) {
                        this@AgentAppState.providers = providers
                        defaultProviderId = providerId
                        defaultModelId = modelId
                        refreshConversationModel()
                    }
                }
        }
    }

    private fun observeCharacterUpdates() {
        scope.launch(Dispatchers.IO) {
            CharacterRepository.characterUpdates().collect { profile ->
                val cardJson = CharacterCardCodec.encodeJson(profile.card)
                withContext(Dispatchers.Main.immediate) {
                    syncCharacterProfile(profile, cardJson)
                }
            }
        }
    }

    private fun syncCharacterProfile(profile: CharacterProfile, cardJson: String) {
        val newName = profile.card.name
        val newAvatar = profile.avatarPath
        val updatedConversations = conversationsById.toMutableMap()
        val updatedTitles = conversationTitles.toMutableMap()
        val unloadedMatchedIds = mutableSetOf<String>()
        var changed = false

        for ((id, state) in conversationsById) {
            val loadedRoleplay = state.roleplay
            when {
                state.isConversationLoaded && loadedRoleplay?.characterId == profile.id -> {
                    val updatedBinding = loadedRoleplay.copy(
                        cardSnapshotJson = cardJson,
                        characterName = newName,
                        avatarPath = newAvatar,
                    )
                    if (updatedBinding != loadedRoleplay) {
                        updatedConversations[id] = state.copy(roleplay = updatedBinding)
                        changed = true
                    }
                    if (id !in manuallyRenamedConversationIds &&
                        updatedTitles[id] == loadedRoleplay.characterName &&
                        loadedRoleplay.characterName != newName
                    ) {
                        updatedTitles[id] = newName
                        if (pendingAutoTitleFallbacks[id] == loadedRoleplay.characterName) {
                            pendingAutoTitleFallbacks[id] = newName
                        }
                        changed = true
                    }
                }

                !state.isConversationLoaded && state.conversationCharacterId == profile.id -> {
                    unloadedMatchedIds += id
                    val oldName = state.conversationCharacterName
                    if (oldName != newName || state.conversationCharacterAvatarPath != newAvatar) {
                        updatedConversations[id] = state.copy(
                            conversationCharacterName = newName,
                            conversationCharacterAvatarPath = newAvatar,
                        )
                        changed = true
                    }
                    if (oldName != null &&
                        id !in manuallyRenamedConversationIds &&
                        updatedTitles[id] == oldName &&
                        oldName != newName
                    ) {
                        updatedTitles[id] = newName
                        changed = true
                    }
                }
            }
        }

        if (!changed && unloadedMatchedIds.isEmpty()) return
        if (changed) {
            conversationsById = updatedConversations
            conversationTitles = updatedTitles
            selectedConversationId?.let { id ->
                updatedConversations[id]?.let { homeState = it }
            }
            refreshConversationSummaries()
        }
        if (unloadedMatchedIds.isNotEmpty()) {
            synchronized(persistenceLock) {
                if (!persistencePaused) {
                    val previous = persistenceJob
                    persistenceJob = scope.launch(Dispatchers.IO) {
                        try {
                            previous?.join()
                            AgentConversationStore.syncCharacterBindings(
                                context = appContext,
                                conversationIds = unloadedMatchedIds,
                                characterId = profile.id,
                                cardSnapshotJson = cardJson,
                                characterName = newName,
                                avatarPath = newAvatar,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            AndroidAgentLogger.error(
                                "Character conversation sync failed: type=${failure.safeLogType()}",
                            )
                        }
                    }
                }
            }
        }
        if (changed) {
            persistConversations()
        }
    }

    /**
     * 选择器、思考强度与上下文窗口统一投影自当前会话的有效模型：
     * 会话绑定的模型仍可用时用它，否则用默认模型。回落只影响显示与发送，不改写会话绑定，
     * 模型重新启用后会话自动回到原模型；真正发送后才把实际模型写入绑定。
     */
    private fun refreshConversationModel() {
        val bound = providers.enabledModel(homeState.modelId)
        val pickerState = if (bound != null) {
            AgentModelPickerProjector.project(providers, bound.provider.id, bound.model.id)
        } else {
            AgentModelPickerProjector.project(providers, defaultProviderId, defaultModelId)
        }
        modelPickerState = pickerState.copy(isChanging = modelPickerState.isChanging)
        val effective = bound ?: providers.enabledModel(pickerState.selectedModel?.id)
        currentReasoningCapabilities = effective?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
        if (!homeState.isConversationLoaded) return
        val resolved = if (isUnboundBlankDraft() && !currentDraftReasoningCustomized) {
            val effort = defaultReasoningEffort(currentReasoningCapabilities)
            homeState.copy(
                thinkingEnabled = effort.enablesReasoning,
                reasoningEffort = effort,
                availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
            )
        } else {
            homeState.withCurrentReasoningCapabilities()
        }
        val conversationId = selectedConversationId
        if (conversationId == null) homeState = decorateWithProactiveState(null, resolved)
        else updateConversation(conversationId, resolved, updateTimestamp = false)
    }

    private fun isUnboundBlankDraft(): Boolean =
        selectedConversationId == null &&
            homeState.messages.isEmpty() &&
            !homeState.hasEarlierMessages

    private fun defaultReasoningEffort(
        capabilities: ModelReasoningCapabilities? = currentReasoningCapabilities,
    ): ReasoningEffort {
        if (!agentBooleanForUi(Prefs.Keys.AGENT_THINKING_ENABLED)) {
            return capabilities?.normalize(ReasoningEffort.OFF) ?: ReasoningEffort.OFF
        }
        val requested = Prefs.defaultReasoningEffort(Prefs.localAgentPreferences())
        return capabilities?.normalize(requested) ?: requested
    }

    private fun observeDefaultReasoningPreferences() {
        val prefs = Prefs.localAgentPreferences() ?: return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != Prefs.Keys.AGENT_THINKING_ENABLED &&
                key != Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT
            ) {
                return@OnSharedPreferenceChangeListener
            }
            scope.launch(Dispatchers.Main.immediate) {
                syncUnboundDraftDefaultReasoning()
            }
        }
        localPrefsListener = listener
        prefs.registerOnSharedPreferenceChangeListener(listener)
        scope.coroutineContext[Job]?.invokeOnCompletion {
            prefs.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    private fun syncUnboundDraftDefaultReasoning() {
        if (!homeState.isConversationLoaded || !isUnboundBlankDraft() || currentDraftReasoningCustomized) return
        val effort = defaultReasoningEffort(currentReasoningCapabilities)
        homeState = homeState.copy(
            thinkingEnabled = effort.enablesReasoning,
            reasoningEffort = effort,
            availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
        )
    }

    private fun AgentChatHomeUiState.withCurrentReasoningCapabilities(): AgentChatHomeUiState {
        val normalized = currentReasoningCapabilities?.normalize(reasoningEffort) ?: ReasoningEffort.OFF
        return copy(
            thinkingEnabled = normalized.enablesReasoning,
            reasoningEffort = normalized,
            availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
        )
    }

    private val AgentChatHomeUiState.effectiveModelId: String?
        get() = providers.enabledModel(modelId)?.model?.id
            ?: AgentModelPickerProjector.project(providers, defaultProviderId, defaultModelId).selectedModel?.id

    fun refreshRuntimeResults() {
        if (!runtimeRecoveryInProgress.compareAndSet(false, true)) {
            runtimeRecoveryPending.set(true)
            return
        }
        scope.launch(Dispatchers.IO) {
            try {
                do {
                    runtimeRecoveryPending.set(false)
                    recoverRuntimeRuns()
                    importArchivedExternalRuns()
                } while (runtimeRecoveryPending.get())
            } finally {
                runtimeRecoveryInProgress.set(false)
                if (runtimeRecoveryPending.compareAndSet(true, false)) {
                    refreshRuntimeResults()
                }
            }
        }
    }

    suspend fun exportBackup(output: OutputStream): EtaBackupSummary =
        EtaBackupRepository.export(appContext, output)

    suspend fun importBackup(input: InputStream): EtaBackupSummary {
        // 全量 zip：先抽出 eta-backup.json 走正常导入，再把 private/ 落到暂存区，
        // 下次进程启动最早期整体覆盖（Room / DataStore 必须在那之前还没打开）。
        //
        // 探测必须用 PushbackInputStream 而不是 mark/reset：
        // contentResolver.openInputStream() 返回的是 FileInputStream 派生流，不支持 mark，
        // reset() 会抛异常被吞掉，但流已经前进 4 字节且无法回退，
        // 后续 JSON 从第 5 字节开始解析 → 必然报「备份文件格式无效」。
        val probe = PushbackInputStream(input, 4)
        val header = ByteArray(4)
        val probeRead = probe.read(header)
        if (probeRead > 0) probe.unread(header, 0, probeRead)
        val isFullZip = probeRead == 4 &&
            header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() &&
            header[2] == 3.toByte() && header[3] == 4.toByte()
        if (isFullZip) {
            val staged = EtaFullBackupArchive.stage(appContext, probe)
            if (staged.privateFiles > 0) {
                AndroidAgentLogger.info(
                    "Full backup staged: files=${staged.privateFiles}, bytes=${staged.privateBytes}",
                )
            }
            // stage 会把 eta-backup.json 一并留在暂存区根目录。
            val document = EtaFullBackupArchive.stagedDocumentFile(appContext)
            if (!document.isFile) {
                throw IllegalStateException("全量包里没有 eta-backup.json")
            }
            return document.inputStream().use { importBackupDocument(it) }
                .copy(pendingRestart = staged.privateFiles > 0)
        }
        return importBackupDocument(probe)
    }

    private suspend fun importBackupDocument(input: InputStream): EtaBackupSummary {
        val locallyBusy = withContext(Dispatchers.Main.immediate) {
            branchingConversationId != null || runStore.hasActiveRuns || conversationsById.values.any { it.isStreaming }
        }
        if (locallyBusy) {
            throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_stop_active_runs))
        }

        val activeRunQuery = withContext(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).queryActiveRuns()
        }
        when (val active = activeRunQuery) {
            is AgentRuntimeClient.ActiveRunsQuery.Known -> {
                if (active.runIds.isNotEmpty()) {
                    throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_stop_active_runs))
                }
            }
            AgentRuntimeClient.ActiveRunsQuery.Unavailable -> {
                throw IllegalStateException(appContext.getString(R.string.ui_misc_backup_runtime_unavailable))
            }
        }

        val pendingPersistence = synchronized(persistenceLock) {
            check(!persistencePaused && branchingConversationId == null) {
                appContext.getString(R.string.ui_misc_backup_wait_persistence)
            }
            persistencePaused = true
            persistenceJob
        }
        var imported = false
        var reloaded = false
        try {
            pendingPersistence?.join()
            return conversationLoadMutex.withLock {
                try {
                    val summary = EtaBackupRepository.import(appContext, input, onCommitted = { imported = true })
                    reloadConversationsAfterBackup()
                    reloaded = true
                    summary
                } catch (failure: Throwable) {
                    if (imported && !reloaded) {
                        try {
                            withContext(NonCancellable) { reloadConversationsAfterBackup() }
                            reloaded = true
                        } catch (reloadFailure: Throwable) {
                            failure.addSuppressed(reloadFailure)
                        }
                    }
                    throw failure
                }
            }
        } finally {
            // 导入已提交但重载失败时内存仍是旧状态，继续暂停，避免覆盖导入结果；重启后按库内数据加载。
            if (!imported || reloaded) {
                synchronized(persistenceLock) { persistencePaused = false }
            }
            // 仅提交前失败才回写旧内存；提交后的清理失败或取消仍以导入数据为准。
            if (!imported) withContext(Dispatchers.Main.immediate + NonCancellable) { persistConversations() }
        }
    }

    private suspend fun reloadConversationsAfterBackup() {
        val snapshot = withContext(Dispatchers.IO) {
            AgentConversationStore.load(appContext)
        }
        withContext(Dispatchers.Main.immediate) {
            conversationSelectionVersion += 1
            cancelHistoryPageLoad()
            conversationSelectionJob?.cancel()
            isLoadingConversation = false
            conversationLoadFailed = false
            contentMatchCache.clear()
            conversationSearchJob?.cancel()
            persistedSearchMatches = emptySet()
            titleGenerationJobs.values.forEach(Job::cancel)
            titleGenerationJobs.clear()
            predictionJob?.cancel()
            pendingAutoTitleFallbacks.clear()
            autoTitleAttemptedIds.clear()
            autoGeneratedTitleIds.clear()
            manuallyRenamedConversationIds.clear()
            selectedConversationId = snapshot.selectedConversationId
            conversationsById = snapshot.conversationsById
            conversationTitles = snapshot.titles
            conversationUpdatedAt = snapshot.updatedAt
            conversationPinnedIds = snapshot.pinnedIds
            conversationProjectIds = snapshot.projectIds
            projects = sortedProjects(snapshot.projects)
            draftProjectId = null
            conversationPersistence = AgentConversationPersistence(snapshot)
            fileAttachmentOwnerVersion += 1
            currentDraftReasoningCustomized = false
            ChatOnlyConversationStore.init(appContext)
            val restoredId = selectedConversationId
            homeState = decorateWithProactiveState(
                conversationId = restoredId,
                state = restoredId
                    ?.let(conversationsById::get)
                    ?.copy(chatOnly = ChatOnlyConversationStore.contains(restoredId))
                    ?: emptyChatState(defaultReasoningEffort(null)),
            )
            refreshConversationModel()
            conversationPaneState = conversationPaneState.copy(
                selectedConversationId = selectedConversationId,
                searchQuery = "",
            )
            refreshConversationSummaries()
        }
    }

    /** 用 checkpoint、终态 outbox 与 active session 一次性对账，避免用进程存活推断 run 状态。 */
    private suspend fun recoverRuntimeRuns() {
        val client = AgentRuntimeClient(appContext, AndroidAgentLogger)
        val checkpoints = withContext(Dispatchers.IO) {
            AgentRunCheckpointStore.list(appContext)
        }
        val initialCompletedQuery = client.queryCompletedRuns()
        if (initialCompletedQuery is AgentRuntimeClient.CompletedRunsQuery.Unavailable) {
            AndroidAgentLogger.warnThrottled("agent_ui_drain_results_failed") {
                "Agent UI pending result recovery failed"
            }
        }
        val initialCompletedRuns =
            (initialCompletedQuery as? AgentRuntimeClient.CompletedRunsQuery.Known)
                ?.runs
                .orEmpty()
        val activeRunQuery = client.queryActiveRuns()
        val terminalRaceQuery = if (
            activeRunQuery is AgentRuntimeClient.ActiveRunsQuery.Known
        ) {
            client.queryCompletedRuns()
        } else {
            initialCompletedQuery
        }
        val terminalRaceCompletedRuns =
            (terminalRaceQuery as? AgentRuntimeClient.CompletedRunsQuery.Known)
                ?.runs
                .orEmpty()
        val directUiCompletedRuns = runCatching {
            AgentRunRecoveryCoordinator.loadPendingUiCompletedRuns(appContext)
        }.getOrDefault(emptyList())
        val completedRuns = (initialCompletedRuns + terminalRaceCompletedRuns + directUiCompletedRuns)
            .associateBy { completed ->
                completed.result.runId.ifBlank { completed.handoff.id }
            }
            .values
            .toList()
        val activeStateKnown = activeRunQuery is AgentRuntimeClient.ActiveRunsQuery.Known
        val terminalStateKnown = terminalRaceQuery is AgentRuntimeClient.CompletedRunsQuery.Known
        val activeRunIds = (activeRunQuery as? AgentRuntimeClient.ActiveRunsQuery.Known)?.runIds.orEmpty()
        val locallyObservedRunIds = withContext(Dispatchers.Main) { runStore.observedRunIds }
        val plan = AgentRunRecoveryCoordinator.plan(
            checkpoints = checkpoints,
            completedRuns = completedRuns,
            activeStateKnown = activeStateKnown,
            terminalStateKnown = terminalStateKnown,
            activeRunIds = activeRunIds,
            locallyObservedRunIds = locallyObservedRunIds,
        )
        val knownRunIds = checkpoints.mapTo(mutableSetOf()) { it.runId }.apply {
            addAll(completedRuns.map { it.result.runId.ifBlank { it.handoff.id } })
            addAll(locallyObservedRunIds)
        }
        val preparingRuns = (activeRunQuery as? AgentRuntimeClient.ActiveRunsQuery.Known)?.runs.orEmpty()
            .filter { it.handoffSource == AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE && it.runId !in knownRunIds }
        val recoveringConversationIds = buildSet {
            plan.completed.forEach { add(AgentUiHandoffPayload.from(it.result.handoff.payload).conversationId) }
            plan.interrupted.forEach { add(AgentUiHandoffPayload.from(it.handoff.payload).conversationId) }
            plan.reattach.forEach { add(AgentUiHandoffPayload.from(it.handoff.payload).conversationId) }
            preparingRuns.forEach { add(it.conversationId) }
        }
        withLoadedConversations(recoveringConversationIds) {
            val orphanRewrites = if (activeStateKnown && terminalStateKnown) withContext(Dispatchers.Main) {
                val observed = checkpoints.mapTo(mutableSetOf()) { it.runId }.apply {
                    addAll(completedRuns.map { it.result.runId })
                    addAll(activeRunIds)
                    addAll(runStore.observedRunIds)
                }
                conversationsById.flatMap { (id, state) ->
                    state.roleplayMessages.pendingRewrites.keys.filterNot { it in observed }.map { id to it }
                }
            } else emptyList()
            if (
                plan.completed.isEmpty() &&
                plan.interrupted.isEmpty() &&
                plan.reattach.isEmpty() && preparingRuns.isEmpty() && orphanRewrites.isEmpty()
            ) {
                return@withLoadedConversations
            }

            val acknowledgeAfterSave = mutableListOf<String>()
            val removeAfterSave = mutableListOf<String>()
            val changed = withContext(Dispatchers.Main) {
                var stateChanged = false
                plan.completed.forEach { recoveryPlan ->
                    val completedRun = recoveryPlan.result
                    val runId = completedRun.result.runId.ifBlank { completedRun.handoff.id }
                    val payload = AgentUiHandoffPayload.from(completedRun.handoff.payload)
                    val conversationId = payload.conversationId
                    val state = conversationsById[conversationId]
                    if (state == null) {
                        // App 请求先保存会话才启动；缺失会话的结果已被用户删除或备份替换，不能重新建会话。
                        acknowledgeAfterSave += runId
                        return@forEach
                    }
                    recoveryPlan.checkpoint?.let { checkpoint ->
                        stateChanged = restoreCheckpointTrace(
                            checkpoint = checkpoint,
                            interrupted = false,
                        ) || stateChanged
                    }
                    val result = completedRun.result
                    val recovery = AgentPendingResultRecovery.apply(
                        state = conversationsById[conversationId] ?: state,
                        runId = runId,
                        result = result,
                        promptSupplement = payload.promptSupplement,
                        supplements = payload.supplements,
                    )
                    if (recovery.alreadyApplied) {
                        acknowledgeAfterSave += runId
                        return@forEach
                    }
                    updateConversation(conversationId, recovery.state)
                    acknowledgeAfterSave += runId
                    stateChanged = true
                }

                plan.interrupted.forEach { checkpoint ->
                    removeAfterSave += checkpoint.runId
                    stateChanged = restoreCheckpointTrace(
                        checkpoint = checkpoint,
                        interrupted = true,
                    ) || stateChanged
                }
                orphanRewrites.forEach { (conversationId, runId) ->
                    conversationsById[conversationId]?.let { state ->
                        updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(state, runId,
                            AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_rewrite_interrupted),
                                operation = AgentRuntimeWire.OP_REWRITE_REPLY)))
                        stateChanged = true
                    }
                }
                if (stateChanged) refreshConversationSummaries()
                stateChanged || acknowledgeAfterSave.isNotEmpty() || removeAfterSave.isNotEmpty()
            }

            if (changed) {
                val saved = withContext(Dispatchers.Main) { persistConversations() }.await()
                if (saved) {
                    val acknowledged = acknowledgeAfterSave.filterTo(mutableSetOf(), client::ackResult)
                    removeAfterSave.forEach { runId ->
                        AgentRunCheckpointStore.remove(appContext, runId)
                    }
                    withContext(Dispatchers.Main) {
                        plan.completed.forEach { completed ->
                            val runId = completed.result.result.runId.ifBlank { completed.result.handoff.id }
                            val id = AgentUiHandoffPayload.from(completed.result.handoff.payload).conversationId
                            if (id in pendingConversationDeletes && runStore.activeRunId(id) == null) {
                                if (runId in acknowledged) deleteSettledConversation(id)
                                else abortPendingConversationDelete(id)
                            }
                        }
                        plan.interrupted.forEach { checkpoint ->
                            val id = AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId
                            if (id in pendingConversationDeletes && runStore.activeRunId(id) == null) {
                                deleteSettledConversation(id)
                            }
                        }
                    }
                }
            }

            plan.reattach.forEach { checkpoint ->
                withContext(Dispatchers.Main) {
                    startReattachedRun(checkpoint.runId,
                        AgentUiHandoffPayload.from(checkpoint.handoff.payload).conversationId,
                        checkpoint.operation, checkpoint.rewriteTargetMessageId)
                }
            }
            preparingRuns.forEach { run ->
                withContext(Dispatchers.Main) { startReattachedRun(run.runId, run.conversationId, run.operation) }
            }
        }
    }

    /** 把安全事件恢复为 UI 轨迹；半截回复不进入模型 history，设备工具也不会重放。 */
    private fun restoreCheckpointTrace(
        checkpoint: AgentRunCheckpointStore.Checkpoint,
        interrupted: Boolean,
    ): Boolean {
        val runId = checkpoint.runId
        if (runId.isBlank()) return false
        val conversationId = AgentUiHandoffPayload
            .from(checkpoint.handoff.payload)
            .conversationId
        val existing = conversationsById[conversationId] ?: return false
        if (AgentRuntimeHistoryReducer.wasApplied(existing, runId)) return false
        if (checkpoint.operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
            val restored = RoleplayConversationReducer.restorePendingRewrite(existing, runId, checkpoint.rewriteTargetMessageId)
            if (interrupted) updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(
                restored, runId, AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_rewrite_interrupted),
                    operation = AgentRuntimeWire.OP_REWRITE_REPLY, rewriteTargetMessageId = checkpoint.rewriteTargetMessageId),
            )) else updateConversation(conversationId, restored)
            return interrupted || restored != existing
        }

        if (!runStore.register(runId, conversationId, observed = false)) return false
        updateConversation(conversationId, existing.copy(isStreaming = true, isCompacting = checkpoint.operation == AgentRuntimeWire.OP_COMPACT))
        restoreRunEvents(runId, checkpoint.events, replayEpochMs = checkpoint.updatedAt)
        flushPendingRunDelta(runId)
        updateRunTrace(runId) { messages ->
            val finalizedThinking = runMessageProjector.finalizeThinking(runId, messages)
            val finalizedText = runMessageProjector.finalizeText(runId, finalizedThinking)
            if (interrupted) {
                val interruptedTools = runMessageProjector.interruptRunningTools(
                    reason = appContext.getString(R.string.system_notice_interrupted),
                    messages = runMessageProjector.finishContextCompaction(
                        runId,
                        finalizedText,
                        appContext.getString(R.string.ui_misc_compaction_interrupted),
                    ),
                )
                val noticeId = "interrupted-$runId"
                if (interruptedTools.any { it.id == noticeId }) {
                    interruptedTools
                } else {
                    interruptedTools + SystemNoticeMessageUi(
                        id = noticeId,
                        code = SystemNoticeCode.Interrupted,
                    )
                }
            } else {
                runMessageProjector.finalizeRun(runId, finalizedText)
            }
        }
        if (interrupted && (checkpoint.contextSnapshot != null || checkpoint.transcript.isNotEmpty())) {
            applyConversationHistoryResult(runId, checkpoint.transcript, checkpoint.contextSnapshot, true)
        }
        conversationsById[conversationId]?.let { state ->
            updateConversation(conversationId, RoleplayConversationReducer.linkRun(state, runId))
        }
        setConversationStreaming(runId, false)
        runMessageProjector.clearRun(runId)
        runStore.remove(runId)
        conversationUpdatedAt = conversationUpdatedAt +
            (conversationId to checkpoint.updatedAt)
        return true
    }

    private fun startReattachedRun(
        runId: String,
        conversationId: String,
        operation: String,
        rewriteTargetMessageId: String? = null,
    ) {
        val existing = conversationsById[conversationId] ?: return
        if (AgentRuntimeHistoryReducer.wasApplied(existing, runId) ||
            !runStore.register(runId, conversationId)) return
        val restored = if (operation == AgentRuntimeWire.OP_REWRITE_REPLY) {
            RoleplayConversationReducer.restorePendingRewrite(existing, runId, rewriteTargetMessageId)
        } else existing
        updateConversation(conversationId, restored.copy(isStreaming = true, isCompacting = operation == AgentRuntimeWire.OP_COMPACT), updateTimestamp = false)
        refreshConversationSummaries()
        val observationJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            val client = AgentRuntimeClient(appContext, AndroidAgentLogger)
            val outcome = runInterruptible {
                client.attachRun(
                    runId = runId,
                    onReplay = { events -> restoreRunEvents(runId, events, replayEpochMs = System.currentTimeMillis()) },
                    onEvent = { event -> enqueueRunEvent(runId, event) },
                )
            }
            when (outcome) {
                is AgentRuntimeClient.AttachOutcome.Completed -> {
                    withContext(Dispatchers.Main) {
                        applyRunResult(
                            runId = runId,
                            rawResult = outcome.result,
                            acknowledgeRuntimeResult = true,
                        )
                    }
                    AgentRunArchiveStore.remove(appContext, runId)
                }
                AgentRuntimeClient.AttachOutcome.NotActive -> {
                    val checkpoint = withContext(Dispatchers.IO) {
                        AgentRunCheckpointStore.list(appContext).firstOrNull { it.runId == runId }
                    }
                    withContext(Dispatchers.Main) {
                        setConversationStreaming(runId, false)
                        runStore.remove(runId)
                        if (checkpoint != null) {
                            restoreCheckpointTrace(checkpoint = checkpoint, interrupted = true)
                        }
                    }
                    recoverRuntimeRuns()
                    withContext(Dispatchers.Main) {
                        if (runStore.activeRunId(conversationId) == null) abortPendingConversationDelete(conversationId)
                    }
                }
                AgentRuntimeClient.AttachOutcome.Unavailable -> withContext(Dispatchers.Main) {
                    setConversationStreaming(runId, false)
                    runStore.remove(runId)
                    abortPendingConversationDelete(conversationId)
                    refreshConversationSummaries()
                }
            }
        }
        runStore.observe(runId, observationJob)
        observationJob.start()
    }

    private suspend fun importArchivedExternalRuns(
        includeIsolatedScheduledKey: String? = null,
        includeMindConversationKey: String? = null,
    ) {
        val existingConversationIds = withContext(Dispatchers.Main.immediate) {
            conversationsById.keys.toSet()
        }
        val archivedRuns = withContext(Dispatchers.IO) {
            AgentRunArchiveStore.list(appContext)
                .filter { run ->
                    val payload = AgentExternalArchivePayload.from(run.handoff.payload) ?: return@filter false
                    when (run.handoff.source) {
                        AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE -> {
                            val scheduled = ScheduledTaskRunContext.fromAdapterPayload(payload.adapterPayload)
                            scheduled?.sessionMode == ScheduledTaskSessionMode.DEDICATED ||
                                (includeIsolatedScheduledKey != null && payload.conversationKey == includeIsolatedScheduledKey)
                        }
                        AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE -> {
                            val targetId = archiveConversationId(run.handoff.source, payload.conversationKey)
                            targetId in existingConversationIds ||
                                (includeMindConversationKey != null && payload.conversationKey == includeMindConversationKey)
                        }
                        else -> true
                    }
                }
        }
        if (archivedRuns.isEmpty()) return

        for (archivedRun in archivedRuns) {
            val payload = AgentExternalArchivePayload.from(archivedRun.handoff.payload) ?: continue
            val conversationId = archiveConversationId(archivedRun.handoff.source, payload.conversationKey)
            val saved = withLoadedConversations(setOf(conversationId)) {
                val importedRunId = withContext(Dispatchers.Main) {
                    importExternalRun(archivedRun).also { refreshConversationSummaries() }
                } ?: return@withLoadedConversations true
                if (!withContext(Dispatchers.Main) { persistConversations() }.await()) return@withLoadedConversations false
                AgentRunArchiveStore.remove(appContext, importedRunId)
                true
            }
            if (!saved) break
        }
    }

    suspend fun openAssistantConversation(conversationKey: String): Boolean =
        openArchivedConversation(AgentRuntimeWire.ETA_VOICE_HANDOFF_SOURCE, conversationKey)

    /** 打开外部入口按 [source] 与 [conversationKey] 归档的会话；先导入尚未入库的归档结果。 */
    suspend fun openArchivedConversation(source: String, conversationKey: String): Boolean {
        if (source.isBlank() || conversationKey.isBlank()) return false
        val targetScheduledKey = if (source == AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE) {
            conversationKey
        } else {
            null
        }
        val targetMindKey = if (source == AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE) {
            conversationKey
        } else {
            null
        }
        importArchivedExternalRuns(
            includeIsolatedScheduledKey = targetScheduledKey,
            includeMindConversationKey = targetMindKey,
        )
        val conversationId = archiveConversationId(
            source = source,
            conversationKey = conversationKey,
        )
        if (source == AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE) {
            val dispatch = withContext(Dispatchers.IO) {
                runCatching {
                    val dao = EtaDatabase.get(appContext).mindDao()
                    dao.findByArchiveConversationKey(conversationKey)
                        ?: dao.findByConversationId(conversationId)
                }.getOrNull()
            }
            if (dispatch != null) {
                materializeOrSyncProactiveConversation(dispatch, conversationId)
                scope.launch(Dispatchers.IO) {
                    runCatching {
                        MindPulseCoordinator.markDispatchOpened(appContext, dispatch.id, conversationId)
                    }
                }
            }
        }
        val exists = withContext(Dispatchers.Main.immediate) { conversationsById[conversationId] != null }
        if (!exists) return false
        ensureConversationLoaded(conversationId)
        withContext(Dispatchers.Main.immediate) {
            selectConversation(conversationId)
        }
        return true
    }

    /**
     * 打开定时任务的某次运行：
     * - 若该次 run 正在后台运行，立即在主聊天中挂载实时事件流（回放已有轨迹 + 实时流式更新）；
     * - 若该次 run 已完成，按需导入归档并切到对应会话以供阅读和继续追问。
     */
    suspend fun openScheduledTaskRun(
        runId: String,
        archiveConversationKey: String,
        taskTitle: String,
        taskPrompt: String,
        isRunning: Boolean,
    ): Boolean {
        if (archiveConversationKey.isBlank()) return false
        importArchivedExternalRuns(includeIsolatedScheduledKey = archiveConversationKey)
        val conversationId = archiveConversationId(
            source = AgentRuntimeWire.SCHEDULED_TASK_HANDOFF_SOURCE,
            conversationKey = archiveConversationKey,
        )
        val shouldAttachLive = isRunning && runId.isNotBlank() && run {
            val active = withContext(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).queryActiveRuns()
            }
            active is AgentRuntimeClient.ActiveRunsQuery.Known && runId in active.runIds
        }

        if (shouldAttachLive) {
            if (withContext(Dispatchers.Main.immediate) { conversationsById[conversationId] != null }) {
                ensureConversationLoaded(conversationId)
            }
            withContext(Dispatchers.Main.immediate) {
                val now = System.currentTimeMillis()
                val effort = defaultReasoningEffort(null)
                val existing = conversationsById[conversationId] ?: emptyChatState(effort)
                if (conversationTitles[conversationId].isNullOrBlank()) {
                    conversationTitles = conversationTitles + (conversationId to taskTitle.ifBlank {
                        appContext.getString(R.string.ui_misc_scheduled_task_default_title)
                    })
                }
                val alreadyHasRun = AgentRuntimeHistoryReducer.wasApplied(existing, runId) ||
                    runStore.activeRunId(conversationId) == runId ||
                    existing.messages.any { it.id == "assistant-$runId" || it.id.startsWith("assistant-$runId-") }
                if (!alreadyHasRun) {
                    updateConversation(
                        conversationId,
                        existing.copy(
                            input = "",
                            isStreaming = true,
                            messages = existing.messages +
                                UserMessageUi(
                                    id = "user-$runId",
                                    content = taskPrompt,
                                ) +
                                AgentMessageUi(
                                    id = "assistant-$runId",
                                    content = "",
                                    isStreaming = true,
                                    renderMarkdown = false,
                                    createdAtMillis = now,
                                ),
                        ),
                    )
                    conversationUpdatedAt = conversationUpdatedAt + (conversationId to now)
                    startReattachedRun(
                        runId = runId,
                        conversationId = conversationId,
                        operation = AgentRuntimeWire.OP_CHAT,
                    )
                } else {
                    if (conversationsById[conversationId] == null) {
                        updateConversation(conversationId, existing)
                    }
                    if (runStore.activeRunId(conversationId) != runId &&
                        !AgentRuntimeHistoryReducer.wasApplied(existing, runId)
                    ) {
                        startReattachedRun(
                            runId = runId,
                            conversationId = conversationId,
                            operation = AgentRuntimeWire.OP_CHAT,
                        )
                    }
                }
                refreshConversationSummaries()
                selectConversation(conversationId)
            }
            return true
        }

        // 若刚刚在查询活跃态瞬间结束，再补扫一次归档避免漏掉最后几十毫秒落盘的结果。
        importArchivedExternalRuns(includeIsolatedScheduledKey = archiveConversationKey)
        val exists = withContext(Dispatchers.Main.immediate) { conversationsById[conversationId] != null }
        if (!exists) return false
        ensureConversationLoaded(conversationId)
        withContext(Dispatchers.Main.immediate) {
            selectConversation(conversationId)
        }
        return true
    }

    private fun importExternalRun(archivedRun: AgentRunArchiveStore.ArchivedRun): String? {
        val runId = archivedRun.result.runId.ifBlank { archivedRun.handoff.id }
        if (runId.isBlank()) return null
        val payload = AgentExternalArchivePayload.from(archivedRun.handoff.payload) ?: return null
        val conversationId = archiveConversationId(
            source = archivedRun.handoff.source,
            conversationKey = payload.conversationKey,
        )
        val archivedEffort = payload.reasoningEffort
            ?: payload.thinkingEnabled?.let(ReasoningEffort::fromLegacy)
            ?: defaultReasoningEffort(null)
        val existingState = conversationsById[conversationId] ?: emptyChatState(
            archivedEffort.enablesReasoning
        ).copy(reasoningEffort = archivedEffort)
        val alreadyImported = AgentRuntimeHistoryReducer.wasApplied(existingState, runId) ||
            existingState.messages.any {
                it is AgentMessageUi &&
                    (it.id == "assistant-$runId" || it.id.startsWith("assistant-$runId-")) &&
                    !it.isStreaming
            }
        if (alreadyImported) return runId

        if (conversationTitles[conversationId].isNullOrBlank()) {
            conversationTitles = conversationTitles + (conversationId to payload.title)
        }
        if (runStore.activeRunId(conversationId) != null ||
            !runStore.register(runId, conversationId, observed = false)) return null
        val isAgentInitiated = payload.agentInitiated || (
            archivedRun.handoff.source == AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE &&
                payload.userText.isBlank() &&
                archivedRun.userImagePreviews.isEmpty()
            )
        val importedProactiveLead = if (isAgentInitiated || payload.dispatchId != null) {
            buildProactiveLeadFromArchivePayload(payload, existingState.proactiveLead)
        } else {
            existingState.proactiveLead
        }
        val appendedMessages = buildList {
            if (!isAgentInitiated) {
                add(
                    UserMessageUi(
                        id = "user-$runId",
                        content = payload.userText,
                        images = archivedRun.userImagePreviews,
                    ),
                )
            }
            add(
                AgentMessageUi(
                    id = "assistant-$runId",
                    content = "",
                    isStreaming = true,
                    renderMarkdown = false,
                ),
            )
        }
        updateConversation(
            conversationId,
            existingState.copy(
                input = "",
                isStreaming = true,
                thinkingEnabled = archivedEffort.enablesReasoning,
                reasoningEffort = archivedEffort,
                pendingImages = emptyList(),
                proactiveLead = importedProactiveLead,
                messages = existingState.messages +
                    UserMessageUi(
                        id = "user-$runId",
                        content = payload.userText,
                        images = archivedRun.userImagePreviews,
                        createdAtMillis = archivedRun.createdAt,
                    ) +
                    AgentMessageUi(
                        id = "assistant-$runId",
                        content = "",
                        isStreaming = true,
                        renderMarkdown = false,
                        createdAtMillis = archivedRun.createdAt,
                    ),
            )
        )
        archivedRun.events.forEach { event -> applyRunEvent(runId, event) }
        applyRunResult(runId, archivedRun.result)
        if (isAgentInitiated) {
            conversationsById[conversationId]?.let { settled ->
                val cleanedMessages = settled.messages.filterNot {
                    it is AgentMessageUi && !it.isStreaming && it.content.isBlank()
                }
                if (cleanedMessages.size != settled.messages.size) {
                    updateConversation(
                        conversationId,
                        settled.copy(messages = cleanedMessages),
                        updateTimestamp = false,
                    )
                }
            }
        }
        conversationUpdatedAt = conversationUpdatedAt + (conversationId to archivedRun.createdAt)
        return runId
    }

    fun updateThinkingEnabled(enabled: Boolean) {
        updateReasoningEffort(ReasoningEffort.fromLegacy(enabled))
    }

    fun updateReasoningEffort(effort: ReasoningEffort) {
        if (!homeState.isConversationLoaded) return
        val normalized = currentReasoningCapabilities?.normalize(effort) ?: ReasoningEffort.OFF
        if (isUnboundBlankDraft()) {
            currentDraftReasoningCustomized = true
        }
        updateCurrentConversation(
            homeState.copy(
                thinkingEnabled = normalized.enablesReasoning,
                reasoningEffort = normalized,
            )
        )
        if (selectedConversationId != null) persistConversations()
    }

    /** 聊天内切换同时改当前会话绑定与默认模型；默认模型供新会话和系统助手入口使用。 */
    fun selectModel(modelId: String) {
        if (
            !homeState.isConversationLoaded ||
            homeState.isStreaming ||
            modelPickerState.isChanging ||
            modelPickerState.selectedModel?.id == modelId
        ) {
            return
        }
        updateCurrentConversation(homeState.copy(modelId = modelId))
        refreshConversationModel()
        if (selectedConversationId != null) persistConversations()
        modelPickerState = modelPickerState.copy(isChanging = true)
        scope.launch(Dispatchers.IO) {
            try {
                RuntimeConfigRepository.setSelectedModelId(modelId)
                RuntimeConfigRepository.syncToRemotePreferences(EtaApp.serviceInstance)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(appContext, appContext.getString(R.string.state_ui_model_switching_failed_please_try_again_later_4af439), Toast.LENGTH_SHORT).show()
                }
            } finally {
                withContext(Dispatchers.Main) {
                    modelPickerState = modelPickerState.copy(isChanging = false)
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        conversationPaneState = conversationPaneState.copy(searchQuery = query)
        conversationSearchJob?.cancel()
        persistedSearchMatches = emptySet()
        contentMatchCache.clear()
        refreshConversationSummaries()
        if (query.isBlank()) return
        conversationSearchJob = scope.launch {
            delay(200)
            try {
                persistedSearchMatches = AgentConversationStore.searchConversationIds(
                    appContext, query.trim(),
                    SystemNoticeCode.entries.filter { noticeText(it).contains(query.trim(), ignoreCase = true) },
                )
                refreshConversationSummaries()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Agent conversation search failed: type=${failure.safeLogType()}")
            }
        }
    }

    fun selectConversation(conversationId: String) {
        if (homeState.messageEdit != null) cancelMessageEdit()
        val state = conversationsById[conversationId] ?: return
        val selectionVersion = ++conversationSelectionVersion
        cancelHistoryPageLoad()
        conversationSelectionJob?.cancel()
        fileAttachmentOwnerVersion += 1
        composerController.reset(initialText = state.input)
        currentDraftReasoningCustomized = false
        selectedConversationId = conversationId
        ChatOnlyConversationStore.init(appContext)
        homeState = state.copy(chatOnly = ChatOnlyConversationStore.contains(conversationId))
        conversationLoadFailed = false
        isLoadingConversation = !state.isConversationLoaded
        conversationPaneState = conversationPaneState.copy(selectedConversationId = conversationId)
        conversationSelectionJob = scope.launch {
            try {
                if (!ensureConversationLoaded(conversationId)) {
                    if (conversationSelectionVersion == selectionVersion) conversationLoadFailed = true
                    return@launch
                }
                if (conversationSelectionVersion != selectionVersion) return@launch
                refreshConversationModel()
                if (homeState.roleplayMessages.pendingRewrites.isNotEmpty()) refreshRuntimeResults()
                if (homeState.modelId != null && providers.enabledModel(homeState.modelId) == null) {
                    modelPickerState.selectedModel?.let { fallback ->
                        Toast.makeText(appContext, appContext.getString(
                            R.string.conversation_model_unavailable, fallback.displayName,
                        ), Toast.LENGTH_SHORT).show()
                    }
                }
                persistConversations()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent conversation load failed: type=${failure.safeLogType()}")
                if (conversationSelectionVersion == selectionVersion) conversationLoadFailed = true
            } finally {
                if (conversationSelectionVersion == selectionVersion) isLoadingConversation = false
            }
        }
    }

    fun retryConversationLoad() {
        selectedConversationId?.let(::selectConversation)
    }

    private suspend fun ensureConversationLoaded(conversationId: String): Boolean =
        withContext(Dispatchers.Main.immediate) {
            conversationLoadMutex.withLock {
                val state = conversationsById[conversationId] ?: return@withLock false
                if (state.isConversationLoaded) return@withLock true
                synchronized(persistenceLock) { persistenceJob }?.join()
                var loaded = AgentConversationStore.loadConversation(appContext, conversationId)
                    ?: return@withLock false
                val current = conversationsById[conversationId] ?: return@withLock false
                val staleBinding = loaded.roleplay
                if (current.conversationCharacterId != null &&
                    staleBinding?.characterId == current.conversationCharacterId &&
                    (staleBinding.characterName != current.conversationCharacterName ||
                        staleBinding.avatarPath != current.conversationCharacterAvatarPath)
                ) {
                    // 角色改名广播已落库，但读到的还是旧快照：等持久化任务结束后重读一次。
                    synchronized(persistenceLock) { persistenceJob }?.join()
                    loaded = AgentConversationStore.loadConversation(appContext, conversationId)
                        ?: return@withLock false
                }
                // 纯聊天标记不在数据库里，落库加载后必须从 SharedPreferences 补回，
                // 否则从库加载完的瞬间 chatOnly 会被默认 false 覆盖，工具又全放出去。
                ChatOnlyConversationStore.init(appContext)
                val restored = loaded.copy(
                    chatOnly = ChatOnlyConversationStore.contains(conversationId),
                    input = current.input,
                    pendingImages = current.pendingImages,
                    pendingFileReferences = current.pendingFileReferences,
                )
                conversationPersistence.adoptConversation(
                    conversationId, restored, conversationTitles[conversationId].orEmpty(),
                    conversationUpdatedAt[conversationId] ?: 0L,
                    conversationId in conversationPinnedIds,
                )
                val latest = conversationsById[conversationId] ?: return@withLock false
                updateConversation(conversationId, restored.copy(
                    input = latest.input,
                    inputPrediction = latest.inputPrediction,
                    pendingImages = latest.pendingImages,
                    pendingFileReferences = latest.pendingFileReferences,
                ), updateTimestamp = false)
                refreshConversationSummaries()
                true
            }
        }

    private suspend fun <T> withLoadedConversations(ids: Set<String>, block: suspend () -> T): T {
        withContext(Dispatchers.Main.immediate) {
            ids.forEach { conversationContentPins[it] = (conversationContentPins[it] ?: 0) + 1 }
        }
        try {
            ids.forEach { id ->
                val loaded = ensureConversationLoaded(id)
                check(loaded || withContext(Dispatchers.Main.immediate) { id !in conversationsById }) {
                    "Conversation content unavailable"
                }
            }
            return block()
        } finally {
            withContext(Dispatchers.Main.immediate + NonCancellable) {
                ids.forEach { id ->
                    val count = (conversationContentPins[id] ?: 1) - 1
                    if (count == 0) conversationContentPins.remove(id) else conversationContentPins[id] = count
                }
                if (ids.isNotEmpty()) persistConversations()
            }
        }
    }

    fun loadEarlierMessages() = changeMessageWindow(loadEarlier = true)

    fun updateHistoryViewport(atLatest: Boolean) {
        if (!atLatest) {
            if (historyPageReleasesEarlier) cancelHistoryPageLoad()
        } else if (AgentConversationStore.shouldReleaseEarlierMessages(homeState.messages.size)) {
            changeMessageWindow(loadEarlier = false)
        }
    }

    private fun changeMessageWindow(loadEarlier: Boolean) {
        val conversationId = selectedConversationId ?: return
        // 流式运行期间允许只读加载更早历史（不打断尾部写入）；释放旧页仍等流式结束。
        if (historyPageJob?.isActive == true || !homeState.isConversationLoaded ||
            (loadEarlier && !homeState.hasEarlierMessages) ||
            (!loadEarlier && homeState.isStreaming) ||
            homeState.messageEdit != null) return
        val pageVersion = ++historyPageVersion
        historyPageReleasesEarlier = !loadEarlier
        historyLoadState = ConversationHistoryLoadState.Loading
        historyPageJob = scope.launch {
            try {
                conversationLoadMutex.withLock {
                    if (historyPageVersion != pageVersion) return@withLock
                    // 翻页或释放旧页都先提交当前窗口，避免覆盖编辑结果或丢弃未保存的记录。
                    val state = conversationsById[conversationId] ?: return@withLock
                    val title = conversationTitles[conversationId].orEmpty()
                    val updatedAt = conversationUpdatedAt[conversationId] ?: 0L
                    check(persistConversations().await()) { "Conversation persistence failed" }
                    if (historyPageVersion != pageVersion) return@withLock
                    val page = if (loadEarlier) {
                        AgentConversationStore.loadEarlierMessages(appContext, conversationId, state.messageStartIndex)
                    } else {
                        AgentConversationStore.loadRecentMessages(appContext, conversationId)
                    }
                    if (historyPageVersion != pageVersion) return@withLock
                    val current = conversationsById[conversationId] ?: return@withLock
                    val streamingNow = current.isStreaming
                    if (!streamingNow && !current.canReplaceMessageWindowOf(state)) return@withLock
                    var window = RoleplayConversationReducer.decorate(state.copy(
                        messages = if (loadEarlier) {
                            page.messages + if (streamingNow) current.messages else state.messages
                        } else {
                            page.messages
                        },
                        messageStartIndex = page.startIndex,
                        hasEarlierMessages = page.hasEarlierMessages,
                    ))
                    window = window.copy(roleplayOriginalContents = AgentConversationStore.loadMessageContents(
                        appContext, conversationId, RoleplayConversationReducer.requiredOriginalContentIds(window),
                    ))
                    // 取消发生在最后一个挂起点之后时，不再提交已作废的旧窗口，避免回滚刚发起的下一次翻页。
                    if (historyPageVersion != pageVersion) return@withLock
                    conversationPersistence.adoptConversation(
                        conversationId, window, title, updatedAt,
                        conversationId in conversationPinnedIds,
                    )
                    val latest = conversationsById[conversationId] ?: return@withLock
                    if (historyPageVersion != pageVersion ||
                        (!latest.isStreaming && !latest.canReplaceMessageWindowOf(state))
                    ) return@withLock
                    updateConversation(conversationId, latest.copy(
                        messages = window.messages,
                        messageStartIndex = window.messageStartIndex,
                        hasEarlierMessages = window.hasEarlierMessages,
                        roleplayOriginalContents = window.roleplayOriginalContents,
                    ), updateTimestamp = false)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Agent message page load failed: type=${failure.safeLogType()}")
                if (historyPageVersion == pageVersion && loadEarlier) {
                    historyLoadState = ConversationHistoryLoadState.Failed
                }
            } finally {
                if (historyPageVersion == pageVersion) {
                    historyPageReleasesEarlier = false
                    if (historyLoadState == ConversationHistoryLoadState.Loading) {
                        historyLoadState = ConversationHistoryLoadState.Idle
                    }
                }
            }
        }
    }

    private fun cancelHistoryPageLoad() {
        historyPageVersion += 1
        historyPageReleasesEarlier = false
        historyPageJob?.cancel()
        historyPageJob = null
        historyLoadState = ConversationHistoryLoadState.Idle
    }

    private suspend fun releaseInactiveConversations(saved: Map<String, AgentChatHomeUiState>) {
        conversationLoadMutex.withLock {
            for ((id, state) in saved) {
                // 较旧的排队保存可能在卸载后重新持有该会话基线，必须再次释放。
                if (conversationsById[id]?.isConversationLoaded != true) {
                    conversationPersistence.forgetConversation(id)
                    continue
                }
                if (!state.isConversationLoaded || id == selectedConversationId || id in conversationContentPins ||
                    state.isStreaming || runStore.activeRunId(id) != null ||
                    state.messageEdit != null || conversationsById[id] !== state) continue
                conversationPersistence.forgetConversation(id)
                if (id == selectedConversationId || id in conversationContentPins ||
                    runStore.activeRunId(id) != null || conversationsById[id] !== state) continue
                conversationsById = conversationsById + (id to AgentConversationStore.unloadConversation(state))
                contentMatchCache.remove(id)
            }
        }
    }

    /** 新建会话自动绑定角色卡时的去重闸门，避免连点新建触发多次查询。 */
    private var roleplayAutoBindInFlight = false

    /**
     * 用户是否显式选择过「不使用角色」。
     *
     * 与 characterForNewChat == null 不是同一件事：后者既可能是「还没选过」（此时应当自动绑定
     * 第一个角色，保持开箱即用），也可能是「主动选了不使用」。没有这个标记时，用户点了
     * 「不使用角色」，新建会话仍会被 bindDefaultCharacterIfNeeded 绑上第一个角色。
     */
    var characterExplicitlyDisabled by mutableStateOf(loadCharacterExplicitlyDisabled())
        private set

    private fun persistCharacterExplicitlyDisabled(disabled: Boolean) {
        characterExplicitlyDisabled = disabled
        runCatching {
            val editor = Prefs.localAgentPreferences()?.edit() ?: return@runCatching
            editor.putBoolean(CHARACTER_FOR_NEW_CHAT_DISABLED_KEY, disabled)
            editor.apply()
        }
    }

    private fun loadCharacterExplicitlyDisabled(): Boolean {
        val hasCharacter = runCatching {
            !Prefs.localAgentPreferences()?.getString(CHARACTER_FOR_NEW_CHAT_KEY, null).isNullOrBlank()
        }.getOrDefault(false)
        if (hasCharacter) {
            // 自愈：旧版本/plain 分支可能把「不使用角色」写成 true 却保留角色，二者不该并存
            runCatching {
                Prefs.localAgentPreferences()?.edit()
                    ?.putBoolean(CHARACTER_FOR_NEW_CHAT_DISABLED_KEY, false)?.apply()
            }
            return false
        }
        return runCatching {
            Prefs.localAgentPreferences()?.getBoolean(CHARACTER_FOR_NEW_CHAT_DISABLED_KEY, false) ?: false
        }.getOrDefault(false)
    }

    /**
     * 新建会话时自动绑定角色卡：角色库为空、当前已有绑定、或会话已开始时不介入。
     * 目标卡由 [CharacterRepository.autoBindTargetId] 决定（未归档里的第一张）。
     */
    private fun bindDefaultCharacterIfNeeded() {
        if (homeState.roleplay != null || homeState.messages.isNotEmpty()) return
        // 用户显式选了「不使用角色」：不要再自动绑第一个角色。
        if (characterExplicitlyDisabled) return
        if (roleplayAutoBindInFlight) return
        roleplayAutoBindInFlight = true
        scope.launch {
            try {
                CharacterRepository.initialize(appContext)
                val targetId = runCatching { CharacterRepository.autoBindTargetId() }.getOrNull() ?: return@launch
                val binding = runCatching { CharacterRepository.binding(targetId) }.getOrNull() ?: return@launch
                if (selectedConversationId != null || homeState.roleplay != null) return@launch
                homeState = homeState.copy(roleplay = binding)
                AndroidAgentLogger.info("new chat auto-bound character: id=$targetId")
            } finally {
                roleplayAutoBindInFlight = false
            }
        }
    }

    /** 侧栏「新建会话」绑定的角色（id to 名称）；非空时新建即进入该角色剧情。 */
    /**
     * 三页 Pager 的当前页索引。
     *
     * 提到 State 层是因为顶栏图标（在 AgentAppShell）和 Pager 本身（在 AgentChatBody）
     * 分属两棵组合树，需要共享同一个值：顶栏高亮跟着滑动走，点图标也能翻页。
     */
    var chatPage by mutableStateOf(0)
        private set

    fun selectChatPage(index: Int) {
        chatPage = index.coerceIn(0, 1)
    }

    var characterForNewChat by mutableStateOf<Pair<String, String>?>(loadCharacterForNewChat())
        private set

    fun setCharacterForNewChat(id: String?, name: String?) {
        val next = if (id.isNullOrBlank()) null else id to name.orEmpty()
        characterForNewChat = next
        // 选中具体角色 -> 解除「不使用」标记；显式清空 -> 记下「不使用」，阻止后续自动绑定。
        persistCharacterExplicitlyDisabled(next == null)
        runCatching {
            val editor = Prefs.localAgentPreferences()?.edit() ?: return@runCatching
            if (next == null) editor.remove(CHARACTER_FOR_NEW_CHAT_KEY)
            else editor.putString(CHARACTER_FOR_NEW_CHAT_KEY, next.first + "|" + next.second)
            editor.apply()
        }
        AndroidAgentLogger.info(
            "new chat character set: id=" + (next?.first ?: "none") + ", name=" + (next?.second ?: "none") +
                ", explicitlyDisabled=" + (next == null)
        )
    }

    /** 绑定角色落 Prefs：重组、切会话或重进 App 都不该丢掉这个选择。 */
    private fun loadCharacterForNewChat(): Pair<String, String>? = runCatching {
        val raw = Prefs.localAgentPreferences()?.getString(CHARACTER_FOR_NEW_CHAT_KEY, null) ?: return null
        val id = raw.substringBefore('|')
        if (id.isBlank()) return null
        id to raw.substringAfter('|', "")
    }.getOrNull()

    suspend fun continueFromQuote(
        sourceId: String,
        selectedText: String,
        draft: String,
        expectedConversationId: String,
        sourceStillCurrent: () -> Boolean = { true },
    ): Boolean = withContext(Dispatchers.Main.immediate) {
        fun available(): Boolean = selectedConversationId == expectedConversationId &&
            !persistencePaused && !isLoadingConversation && homeState.isConversationLoaded &&
            !homeState.isStreaming && !homeState.isCompacting && homeState.messageEdit == null &&
            homeState.roleplayMessages.pendingRewrites.isEmpty() &&
            runStore.activeRunId(expectedConversationId) == null &&
            expectedConversationId !in pendingConversationDeletes
        if (selectedText.isBlank() || branchingConversationId != null || !available() ||
            !sourceStillCurrent()) return@withContext false
        val source = homeState.messages.singleOrNull { it.id == sourceId }
        if (source !is UserMessageUi && source !is AgentMessageUi) return@withContext false
        // SelectionContainer 暴露的是渲染后纯文本（可能跨 Markdown 标记），
        // 所以不能用原始源码子串匹配来校验选区。
        val selectionVersion = conversationSelectionVersion
        branchingConversationId = expectedConversationId
        try {
            updateCurrentConversation(homeState.copy(input = draft), updateTimestamp = false)
            val savedSource = homeState
            if (!persistConversations().await()) return@withContext false
            // await 期间可能发生导航、编辑、启动运行或更新草稿，任一情况都中止且不重置。
            if (!available() || conversationSelectionVersion != selectionVersion ||
                homeState !== savedSource || !sourceStillCurrent()) return@withContext false
            val quote = io.github.mangi.eta.ui.components.custom.quoteWithDraft(selectedText, "")
            // 这一段 Main 块内没有挂起点：重建后的输入框一出生就带引用，
            // inputSyncVersion 覆盖同一组合内的消费者，不依赖定时器。
            createConversation()
            homeState = homeState.copy(
                input = quote,
                inputSyncVersion = savedSource.inputSyncVersion + 1,
                focusInputOnSync = true,
            )
            true
        } finally {
            branchingConversationId = null
        }
    }

    fun createConversation(projectId: String? = null) {
        // 显式指定项目时落该项目的草稿归属；不指定时沿用「当前选中的项目」，
        // 避免在项目里点新建对话却跑到「未分组」。
        val requested = projectId ?: draftProjectId
        draftProjectId = requested?.takeIf { id -> projects.any { it.id == id } }
        // 选定了角色就按角色开会话；这里必须跳过，否则 startCharacterConversation 内部
        // 再调 createConversation 会无限递归。
        val bound = characterForNewChat
        if (bound != null) {
            // 角色分支也必须带上刚定的项目归属，否则会掉回「未分组」。
            newConversationWithCharacter(bound.first, projectId = draftProjectId)
            return
        }
        createPlainConversation()
    }

    /**
     * 新建会话时用户明确选了「不带角色」：纯聊天，且不能被
     * [bindDefaultCharacterIfNeeded] 自动补绑角色库里的第一张卡。
     */
    fun createConversationWithoutCharacter() {
        // 「不使用角色」与「新对话角色」互斥：先清掉已选角色（内存 + Prefs），避免状态并存
        setCharacterForNewChat(null, null)
        characterExplicitlyDisabled = true
        runCatching {
            val editor = Prefs.localAgentPreferences()?.edit() ?: return@runCatching
            editor.putBoolean(CHARACTER_FOR_NEW_CHAT_DISABLED_KEY, true)
            editor.apply()
        }
        createPlainConversation()
    }

    /** 新建对话时选定了角色也要继承当前选中的项目，否则会话落到「未分组」。 */
    fun newConversationWithCharacter(characterId: String, projectId: String? = null) {
        val requested = projectId ?: draftProjectId
        if (requested != null) draftProjectId = requested.takeIf { id -> projects.any { it.id == id } }
        scope.launch {
            val profile = runCatching { CharacterRepository.get(characterId) }.getOrNull()
            if (profile == null) {
                AndroidAgentLogger.warn("new chat character missing: id=$characterId")
                createPlainConversation()
                return@launch
            }
            val binding = runCatching { CharacterRepository.binding(characterId) }.getOrNull()
            if (binding == null) {
                AndroidAgentLogger.warn("new chat character binding missing: id=$characterId")
                createPlainConversation()
                return@launch
            }
            AndroidAgentLogger.info("new chat with character: id=$characterId name=${profile.card.name}")
            startCharacterConversation(binding, profile.card.firstMessage)
        }
    }

    /** 新建一个纯聊天会话：不向模型声明任何工具，只做文本对话。 */
    fun createChatOnlyConversation() {
        // 会话 ID 要等首次落库才有，先置位，首次持久化时补上标记。
        pendingChatOnlyConversation = true
        createPlainConversation(chatOnly = true)
    }

    private fun createPlainConversation(chatOnly: Boolean = false) {
        conversationSelectionVersion += 1
        cancelHistoryPageLoad()
        conversationSelectionJob?.cancel()
        isLoadingConversation = false
        conversationLoadFailed = false
        if (homeState.messageEdit != null) cancelMessageEdit()
        fileAttachmentOwnerVersion += 1
        composerController.reset()
        currentDraftReasoningCustomized = false
        selectedConversationId = null
        homeState = emptyChatState(defaultReasoningEffort()).copy(chatOnly = chatOnly)
        refreshConversationModel()
        conversationPaneState = conversationPaneState.copy(
            selectedConversationId = null,
            activeProjectId = draftProjectId?.takeIf { id -> projects.any { it.id == id } },
            searchQuery = "",
        )
        refreshConversationSummaries()
        persistConversations()
        bindDefaultCharacterIfNeeded()
    }

    fun branchConversation(conversationId: String, messageId: String, draftText: String = homeState.input) {
        if (selectedConversationId != conversationId || branchingConversationId != null || persistencePaused ||
            !homeState.isConversationLoaded || homeState.isStreaming || homeState.isCompacting ||
            homeState.messageEdit != null || homeState.roleplayMessages.pendingRewrites.isNotEmpty() ||
            runStore.activeRunId(conversationId) != null || conversationId in pendingConversationDeletes) return
        val selectionVersion = conversationSelectionVersion
        val branchId = newConversationId()
        val baseTitle = appContext.getString(R.string.conversation_branch_title,
            conversationTitles[conversationId].orEmpty().ifBlank { appContext.getString(R.string.conversation_unnamed) })
        val taken = conversationTitles.values.toSet()
        var title = baseTitle
        var number = 2
        while (title in taken) title = "$baseTitle ${number++}"
        branchingConversationId = conversationId
        updateCurrentConversation(homeState.copy(input = draftText), updateTimestamp = false)
        val sourceSaved = persistConversations()
        scope.launch {
            try {
                check(sourceSaved.await()) { "conversation_branch_source_save_failed" }
                // 事务提交后必须完成保存基线和 Main 状态的登记；页面销毁不能留下会被旧快照删除的分支。
                withContext(NonCancellable) {
                    val now = System.currentTimeMillis()
                    val created = synchronized(persistenceLock) {
                        check(!persistencePaused) { "conversation_branch_persistence_paused" }
                        val previous = persistenceJob
                        val persistence = conversationPersistence
                        async(Dispatchers.IO) {
                            previous?.join()
                            persistence.branch(appContext, conversationId, messageId, branchId, title, now, conversationProjectIds[conversationId])
                        }.also { persistenceJob = it }
                    }.await()
                    withContext(Dispatchers.Main.immediate) {
                        conversationTitles = conversationTitles + (branchId to title)
                        conversationUpdatedAt = conversationUpdatedAt + (branchId to now)
                        conversationProjectIds[conversationId]?.let { pid ->
                            conversationProjectIds = conversationProjectIds + (branchId to pid)
                        }
                        updateConversation(branchId, created, updateTimestamp = false)
                        refreshConversationSummaries()
                        if (selectedConversationId == conversationId && conversationSelectionVersion == selectionVersion && !homeState.isStreaming) {
                            selectConversation(branchId)
                        }
                        persistConversations()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ConversationBranchUnavailable) {
                Toast.makeText(appContext, R.string.conversation_branch_unavailable, Toast.LENGTH_LONG).show()
            } catch (failure: Exception) {
                AndroidAgentLogger.error("Conversation branch failed: type=${failure.safeLogType()}")
                Toast.makeText(appContext, R.string.conversation_branch_failed, Toast.LENGTH_LONG).show()
            } finally {
                branchingConversationId = null
            }
        }
    }

    /**
     * 用指定角色新建一轮对话：侧栏「新建会话」时选角色走的就是这条路。
     *
     * 与角色详情页的「开始对话」等价，只是入口在侧栏，不需要先打开角色卡。
     */
    fun startCharacterConversation(binding: RoleplayBinding, greeting: String, projectId: String? = null) {
        val requested = projectId ?: draftProjectId
        draftProjectId = requested?.takeIf { id -> projects.any { it.id == id } }
        createPlainConversation()
        val id = newConversationId()
        val greetingId = "greeting-$id"
        val text = CharacterMacros.expand(
            text = greeting, card = CharacterCardCodec.decodeJson(binding.cardSnapshotJson),
            userName = binding.userName, userDescription = binding.userDescription,
        )
        val transcript = if (text.isBlank()) emptyList() else listOf(
            AgentModelClient.ConversationMessage(role = "assistant", content = text, messageId = greetingId),
        )
        currentDraftReasoningCustomized = false
        selectedConversationId = id
        homeState = emptyChatState(defaultReasoningEffort()).withCurrentReasoningCapabilities().copy(
            roleplay = binding,
            history = transcript,
            journal = transcript,
            messages = if (text.isBlank()) emptyList() else listOf(AgentMessageUi(greetingId, text, characterEditable = true)),
            roleplayMessages = RoleplayMessageState(links = if (text.isBlank()) emptyMap() else mapOf(
                greetingId to RoleplayMessageLink(greetingId),
            )),
        )
        conversationTitles = conversationTitles + (id to binding.characterName)
        draftProjectId?.takeIf { pid -> projects.any { it.id == pid } }?.let { pid ->
            conversationProjectIds = conversationProjectIds + (id to pid)
        }
        updateConversation(id, homeState)
        conversationPaneState = conversationPaneState.copy(selectedConversationId = id, searchQuery = "")
        refreshConversationSummaries()
        persistConversations()
    }

    fun selectReplyCandidate(messageId: String, index: Int) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val updated = RoleplayConversationReducer.select(homeState, messageId, index) ?: return
        updateCurrentConversation(updated)
        refreshConversationSummaries()
        persistConversations()
    }

    fun deleteConversation(conversationId: String) {
        val runId = runStore.activeRunId(conversationId)
        if (runId != null) {
            pendingConversationDeletes.add(conversationId)
            stopRun(runId)
            return
        }
        deleteSettledConversation(conversationId)
    }

    private fun deleteSettledConversation(conversationId: String) {
        pendingConversationDeletes.remove(conversationId)
        titleGenerationJobs.remove(conversationId)?.cancel()
        pendingAutoTitleFallbacks.remove(conversationId)
        autoTitleAttemptedIds.remove(conversationId)
        autoGeneratedTitleIds.remove(conversationId)
        manuallyRenamedConversationIds.remove(conversationId)
        BrowserSessionRegistry.requestRemove(conversationId)
        io.github.mangi.eta.agent.subagent.SubagentSessionStore.clearConversation(conversationId)
        val wasSelected = selectedConversationId == conversationId
        conversationsById = conversationsById - conversationId
        conversationTitles = conversationTitles - conversationId
        conversationUpdatedAt = conversationUpdatedAt - conversationId
        conversationPinnedIds = conversationPinnedIds - conversationId
        conversationProjectIds = conversationProjectIds - conversationId
        if (wasSelected) {
            conversationSelectionVersion += 1
            cancelHistoryPageLoad()
            conversationSelectionJob?.cancel()
            isLoadingConversation = false
            conversationLoadFailed = false
            fileAttachmentOwnerVersion += 1
            val nextId = conversationsById.keys.firstOrNull()
            if (nextId != null) {
                selectedConversationId = nextId
                homeState = conversationsById.getValue(nextId)
            } else {
                currentDraftReasoningCustomized = false
                selectedConversationId = null
                homeState = emptyChatState(defaultReasoningEffort())
            }
            if (nextId != null) selectConversation(nextId) else refreshConversationModel()
        }
        conversationPaneState = conversationPaneState.copy(selectedConversationId = selectedConversationId)
        refreshConversationSummaries()
        persistConversations()
    }

    private fun abortPendingConversationDelete(conversationId: String) {
        if (pendingConversationDeletes.remove(conversationId)) {
            Toast.makeText(appContext, R.string.conversation_delete_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    fun renameConversation(conversationId: String, title: String) {
        val trimmed = title.trim()
        if (trimmed.isBlank()) return
        titleGenerationJobs.remove(conversationId)?.cancel()
        pendingAutoTitleFallbacks.remove(conversationId)
        autoTitleAttemptedIds.remove(conversationId)
        autoGeneratedTitleIds.remove(conversationId)
        manuallyRenamedConversationIds.add(conversationId)
        conversationTitles = conversationTitles + (conversationId to trimmed)
        conversationUpdatedAt = conversationUpdatedAt + (conversationId to System.currentTimeMillis())
        refreshConversationSummaries()
        persistConversations()
    }

    fun toggleConversationPin(conversationId: String) {
        if (conversationId !in conversationsById) return
        conversationPinnedIds = if (conversationId in conversationPinnedIds) {
            conversationPinnedIds - conversationId
        } else {
            conversationPinnedIds + conversationId
        }
        refreshConversationSummaries()
        persistConversations()
    }

    suspend fun exportConversationMarkdown(conversationId: String): String? {
        if (conversationId !in conversationsById) return null
        if (!persistConversations().await()) error(appContext.getString(R.string.conversation_persistence_failed))
        val title = conversationTitles[conversationId]?.takeIf { it.isNotBlank() }
            ?: appContext.getString(R.string.conversation_unnamed)
        return withContext(Dispatchers.IO) { ConversationMarkdownExporter.export(
            title = title,
            messages = AgentConversationStore.loadAllMessages(appContext, conversationId),
            labels = ConversationMarkdownExporter.Labels(
                user = appContext.getString(R.string.conversation_export_user),
                assistant = appContext.getString(R.string.conversation_export_assistant),
                thinking = appContext.getString(R.string.conversation_export_thinking),
                toolLineFormat = appContext.getString(R.string.conversation_export_tool_line),
                toolsLineFormat = appContext.getString(R.string.conversation_export_tools_line),
                argumentsFormat = appContext.getString(R.string.conversation_export_tool_arguments),
                resultFormat = appContext.getString(R.string.conversation_export_tool_result),
                imagesFormat = appContext.getString(R.string.conversation_export_images),
                toolStatusRunning = appContext.getString(R.string.tool_status_running),
                toolStatusSuccess = appContext.getString(R.string.tool_status_success),
                toolStatusFailed = appContext.getString(R.string.tool_status_failed),
                toolStatusUnknown = appContext.getString(R.string.tool_status_unknown),
                noticeStopped = noticeText(SystemNoticeCode.Stopped),
                noticeEmptyResult = noticeText(SystemNoticeCode.EmptyResult),
                noticeModelRetry = noticeText(SystemNoticeCode.ModelRetry),
                noticeContextCompaction = noticeText(SystemNoticeCode.ContextCompaction),
                noticeRuntimeFailed = noticeText(SystemNoticeCode.RuntimeFailed),
                noticeInterrupted = noticeText(SystemNoticeCode.Interrupted),
            ),
        ) }
    }

    private fun noticeText(code: SystemNoticeCode): String = appContext.getString(
        when (code) {
            SystemNoticeCode.Stopped -> R.string.system_notice_stopped
            SystemNoticeCode.EmptyResult -> R.string.system_notice_empty_result
            SystemNoticeCode.ContextCompaction -> R.string.context_compaction
            SystemNoticeCode.ModelRetry -> R.string.system_notice_model_retry
            SystemNoticeCode.RuntimeFailed -> R.string.system_notice_runtime_failed
            SystemNoticeCode.Interrupted -> R.string.system_notice_interrupted
            SystemNoticeCode.OutputLimitTruncated -> R.string.system_notice_output_limit_truncated
        },
    )

    /** 把输入框内容立刻插入正在运行的对话（steer），没有运行中任务时退化为普通发送。 */
    fun injectIntoRun() {
        if (!homeState.isConversationLoaded || homeState.isCompacting) return
        if (!homeState.isStreaming) {
            // 没有运行中任务时退化为普通发送，避免按钮点了没反应。
            sendCurrentMessage()
            return
        }
        val prompt = homeState.input.trim()
        val injectImages = homeState.pendingImages
        if (prompt.isBlank() && injectImages.isEmpty()) return
        val fileReferences = homeState.pendingFileReferences.map { it.reference }
        if (
            !AgentFileReferencePolicy.canSend(
                references = fileReferences,
                terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                    (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
            )
        ) {
            Toast.makeText(
                appContext,
                appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val item = QueuedMessageUi(
            id = "inject-${UUID.randomUUID()}",
            content = prompt,
            pendingImages = injectImages,
            pendingFileReferences = homeState.pendingFileReferences,
            immediateInterrupt = true,
        )
        updateCurrentConversation(
            state = homeState.copy(
                input = "",
                pendingImages = emptyList(),
                pendingFileReferences = emptyList(),
                inputSyncVersion = homeState.inputSyncVersion + 1,
            ),
            updateTimestamp = false,
        )
        steerToActiveRun(selectedConversationId, item)
    }

    fun sendCurrentMessage(submittedText: String? = null) {
        submitOrQueueCurrentMessage(submittedText = submittedText, immediateInterrupt = false)
    }

    fun interruptAndSendCurrentMessage(submittedText: String? = null) {
        submitOrQueueCurrentMessage(submittedText = submittedText, immediateInterrupt = true)
    }

    fun steerQueuedMessage(id: String) {
        if (!homeState.isConversationLoaded) return
        val target = homeState.queuedMessages.firstOrNull { it.id == id } ?: return
        if (homeState.isStreaming && !homeState.isCompacting) {
            val fileReferences = target.pendingFileReferences.map { it.reference }
            if (
                !AgentFileReferencePolicy.canSend(
                    references = fileReferences,
                    terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                        (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
                )
            ) {
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                    Toast.LENGTH_SHORT,
                ).show()
                return
            }
            val (nextState, promoted) = AgentMessageQueueReducer.promoteToInterrupt(homeState, id)
            if (promoted == null) return
            updateCurrentConversation(nextState, updateTimestamp = false)
            steerToActiveRun(selectedConversationId, promoted)
        } else if (!homeState.isStreaming) {
            val (nextState, promoted) = AgentMessageQueueReducer.promoteToInterrupt(homeState, id)
            if (promoted == null) return
            updateCurrentConversation(nextState, updateTimestamp = false)
            dispatchQueuedMessage(selectedConversationId, promoted)
        }
    }

    fun recallQueuedMessage(id: String, currentDraftText: String) {
        if (!homeState.isConversationLoaded) return
        val target = homeState.queuedMessages.firstOrNull { it.id == id } ?: return
        val currentInlineTokens = composerUiState.inlineTokens
        val nextState = AgentMessageQueueReducer.recallToDraft(
            state = homeState,
            currentInputText = currentDraftText,
            id = id,
        ) ?: return
        val (restoredText, restoredTokens) = ComposerSubmissionResolver.restoreFromQueued(
            currentDraftText = currentDraftText,
            currentInlineTokens = currentInlineTokens,
            queuedContent = target.content,
            explicitSkills = target.explicitSkills,
            contextReferences = target.contextReferences,
        )
        composerController.reset(initialTokens = restoredTokens, initialText = restoredText)
        updateCurrentConversation(nextState.copy(input = restoredText), updateTimestamp = false)
    }

    fun removeQueuedMessage(id: String) {
        if (!homeState.isConversationLoaded) return
        val nextState = AgentMessageQueueReducer.remove(homeState, id)
        if (nextState !== homeState) {
            updateCurrentConversation(nextState, updateTimestamp = false)
        }
    }

    private fun submitOrQueueCurrentMessage(
        submittedText: String?,
        immediateInterrupt: Boolean,
    ) {
        if (!homeState.isConversationLoaded || homeState.isCompacting ||
            selectedConversationId in pendingConversationDeletes) return
        val rawInput = (submittedText ?: homeState.input)
        val activeInlineTokens = composerUiState.inlineTokens

        // 直接键入本地斜杠控制指令时前置截断执行，绝不入队也不发往模型。
        val directCommand = ComposerSubmissionResolver.parseDirectSlashCommand(
            rawText = rawInput,
            inlineTokens = activeInlineTokens,
            isEditingMessage = homeState.messageEdit != null,
        )
        if (directCommand != null) {
            composerController.reset()
            when (directCommand) {
                is ComposerDirectCommandIntent.Builtin -> executeComposerBuiltinCommand(directCommand.commandId)
            }
            return
        }

        val pendingImages = homeState.pendingImages
        val pendingFileReferences = homeState.pendingFileReferences
        val resolved = ComposerSubmissionResolver.resolveSubmission(
            rawText = rawInput,
            inlineTokens = activeInlineTokens,
            pendingFileReferences = pendingFileReferences,
            conversationsById = conversationPaneState.conversations.associateBy { it.id },
            currentConversationId = selectedConversationId,
        )
        val prompt = resolved.requestText
        val mergedFileReferences = resolved.mergedFileReferences
        val explicitSkills = resolved.explicitSkills
        val directives = resolved.directives

        if (
            prompt.isBlank() &&
            pendingImages.isEmpty() &&
            mergedFileReferences.isEmpty() &&
            explicitSkills.isEmpty() &&
            !resolved.hasDirectives
        ) {
            return
        }
        if (!homeState.isStreaming) {
            homeState.messageEdit?.takeIf { it.preserveFollowingMessages }?.let { edit ->
                val updated = RoleplayConversationReducer.edit(homeState, edit.targetMessageId, prompt) ?: return
                composerController.reset(initialTokens = edit.previousInlineTokens, initialText = edit.previousInput)
                updateCurrentConversation(updated.copy(
                    input = edit.previousInput,
                    pendingImages = edit.previousImages,
                    pendingFileReferences = edit.previousFileReferences,
                    messageEdit = null,
                ))
                refreshConversationSummaries()
                persistConversations()
                return
            }
        }
        if (
            !AgentFileReferencePolicy.canSend(
                references = mergedFileReferences,
                terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                    (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
            )
        ) {
            Toast.makeText(
                appContext,
                appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }

        // 将内联 `@文件` 与 `+` 附件条按绝对路径合并去重为统一的 `PendingFileReferenceUi` 列表。
        val existingByPath = pendingFileReferences.associateBy { it.reference.absolutePath }
        val mergedPendingFiles = mergedFileReferences.mapIndexed { idx, ref ->
            existingByPath[ref.absolutePath] ?: PendingFileReferenceUi(
                id = "inline-file-$idx-${UUID.randomUUID()}",
                reference = ref,
            )
        }

        if (homeState.isStreaming) {
            // 带图片的插话同样走 steering：图片随补充消息插入下一轮，不再排到当前任务结束后。
            val candidateQueued = QueuedMessageUi(
                id = "queue-${UUID.randomUUID()}",
                content = prompt,
                pendingImages = pendingImages,
                pendingFileReferences = mergedPendingFiles,
                immediateInterrupt = false,
                explicitSkills = explicitSkills,
                contextReferences = directives.contextReferences,
            )
            val canSteerNow = AgentMessageQueueReducer.canSteerInActiveRun(candidateQueued)
            val queued = candidateQueued.copy(immediateInterrupt = immediateInterrupt && canSteerNow)
            composerController.reset()
            updateCurrentConversation(
                state = if (immediateInterrupt && !canSteerNow) {
                    AgentMessageQueueReducer.enqueueAtHead(homeState, queued)
                } else {
                    AgentMessageQueueReducer.enqueue(homeState, queued)
                },
                updateTimestamp = false,
            )
            if (immediateInterrupt && canSteerNow) {
                steerToActiveRun(selectedConversationId, queued)
            }
            return
        }

        val edit = homeState.messageEdit
        if (edit == null &&
            selectedConversationId?.isReadOnlyExternalArchiveConversation() == true &&
            !isProactiveMindConversation(selectedConversationId, homeState)
        ) {
            moveCurrentDraftToNewConversation()
        }

        val editBoundary = edit?.let {
            AgentConversationRevisionReducer.boundary(homeState, it.targetMessageId)
        }
        if (edit != null && editBoundary == null) {
            cancelMessageEdit()
            return
        }

        val conversationId = selectedConversationId ?: newConversationId().also {
            selectedConversationId = it
            draftProjectId?.takeIf { id -> projects.any { it.id == id } }?.let { pid ->
                conversationProjectIds = conversationProjectIds + (it to pid)
            }
            draftProjectId = null
            // 纯聊天会话此刻才拿到 id：立刻登记，之后切走/重启都能还原。
            if (pendingChatOnlyConversation) {
                ChatOnlyConversationStore.init(appContext)
                ChatOnlyConversationStore.mark(it)
                pendingChatOnlyConversation = false
            }
        }
        composerController.reset()
        dispatchMessageToConversation(
            conversationId = conversationId,
            state = homeState,
            prompt = prompt,
            pendingImages = pendingImages,
            pendingFileReferences = mergedPendingFiles,
            explicitSkills = explicitSkills,
            directives = directives,
            editBoundary = editBoundary,
        )
    }

    private fun steerToActiveRun(
        conversationId: String?,
        item: QueuedMessageUi,
    ) {
        val targetConversationId = conversationId ?: return
        fun demoteToQueueHead() {
            val current = conversationsById[targetConversationId] ?: return
            val demoted = AgentMessageQueueReducer.clearInterruptFlag(current, item.id)
            if (demoted !== current) {
                updateConversation(targetConversationId, demoted, updateTimestamp = false)
            }
        }
        val activeRunId = runStore.activeRunId(targetConversationId)
        val steerPrompt = AgentFileReferencePromptCodec.format(
            item.content,
            item.pendingFileReferences.map { it.reference },
        ).trim()
        val steerImages = item.pendingImages.map { it.dataUrl }
        if (activeRunId == null || (steerPrompt.isBlank() && steerImages.isEmpty())) {
            demoteToQueueHead()
            return
        }
        scope.launch(Dispatchers.IO) {
            val outcome = AgentRuntimeClient(appContext, AndroidAgentLogger).steerRun(activeRunId, steerPrompt, steerImages)
            withContext(Dispatchers.Main) {
                val current = conversationsById[targetConversationId] ?: return@withContext
                if (current.queuedMessages.none { it.id == item.id }) return@withContext
                when (outcome) {
                    is AgentRuntimeClient.SteerOutcome.Accepted -> {
                        val updated = AgentMessageQueueReducer.remove(current, item.id)
                        if (updated !== current) {
                            updateConversation(targetConversationId, updated, updateTimestamp = false)
                        }
                        if (outcome.supplementIndex > 0) {
                            insertSupplementMessage(
                                runId = activeRunId,
                                index = outcome.supplementIndex,
                                text = steerPrompt,
                                images = steerImages,
                                persist = true,
                            )
                        }
                    }
                    AgentRuntimeClient.SteerOutcome.Rejected,
                    AgentRuntimeClient.SteerOutcome.Unavailable,
                    -> demoteToQueueHead()
                }
            }
        }
    }

    private fun dispatchQueuedMessage(
        conversationId: String?,
        item: QueuedMessageUi,
    ) {
        val targetConversationId = conversationId ?: return
        if (targetConversationId in pendingConversationDeletes) return
        val state = conversationsById[targetConversationId] ?: return
        if (state.isStreaming || state.isCompacting) return
        val fileReferences = item.pendingFileReferences.map { it.reference }
        if (
            !AgentFileReferencePolicy.canSend(
                references = fileReferences,
                terminalToolsEnabled = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS) &&
                    (Prefs.isToolEnabled("read_file") || Prefs.isToolEnabled("terminal")),
            )
        ) {
            Toast.makeText(
                appContext,
                appContext.getString(R.string.state_ui_file_path_reference_requires_opening_the_termina_deca4c),
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        val queuedDirectives = AgentComposerDirectives(
            explicitSkillIds = item.explicitSkills.map { it.skillId },
            contextReferences = item.contextReferences,
        )
        dispatchMessageToConversation(
            conversationId = targetConversationId,
            state = state,
            prompt = item.content,
            pendingImages = item.pendingImages,
            pendingFileReferences = item.pendingFileReferences,
            explicitSkills = item.explicitSkills,
            directives = queuedDirectives,
            editBoundary = null,
            preserveCurrentDraft = true,
        )
    }

    private fun dispatchMessageToConversation(
        conversationId: String,
        state: AgentChatHomeUiState,
        prompt: String,
        pendingImages: List<PendingImageUi>,
        pendingFileReferences: List<PendingFileReferenceUi>,
        explicitSkills: List<AgentExplicitSkillInvocation> = emptyList(),
        directives: AgentComposerDirectives = AgentComposerDirectives.EMPTY,
        editBoundary: AgentConversationRevisionReducer.Boundary?,
        preserveCurrentDraft: Boolean = false,
    ) {
        val fileReferences = pendingFileReferences.map { it.reference }
        val runtimePrompt = AgentFileReferencePromptCodec.format(prompt, fileReferences)
        val persistedUserContent = AgentComposerMessageCodec.format(
            request = prompt,
            fileReferences = fileReferences,
            explicitSkills = explicitSkills,
        )
        val runId = "run-${UUID.randomUUID()}"
        val userMessage = UserMessageUi(
            id = editBoundary?.userMessage?.id ?: "user-$runId",
            content = persistedUserContent,
            images = pendingImages.map { it.dataUrl },
            isEdited = editBoundary != null,
            createdAtMillis = editBoundary?.userMessage?.createdAtMillis?.takeIf { it > 0L }
                ?: System.currentTimeMillis(),
        )
        val history = editBoundary?.historyPrefix ?: state.history
        val messages = if (editBoundary == null) {
            state.messages + userMessage
        } else {
            state.messages.take(editBoundary.userMessageIndex) + userMessage
        }
        val userHistoryMessage = AgentModelClient.buildUserHistoryMessage(
            text = runtimePrompt,
            images = pendingImages.toHistoryImages(),
        ).copy(messageId = userMessage.id)

        val currentTitle = conversationTitles[conversationId]
        val oldAutoTitle = editBoundary
            ?.takeIf { it.userMessageIndex == 0 }
            ?.userMessage
            ?.content
            ?.defaultConversationTitleFromMessage()
        val nextAutoTitle = defaultConversationTitle(prompt, fileReferences, explicitSkills, directives.contextReferences)
        val roleplay = state.roleplay
        val hasPriorUserMessages = state.hasEarlierMessages || state.messages.any { it is UserMessageUi }
        val isInitialTurn = editBoundary == null &&
            !conversationId.isReadOnlyExternalArchiveConversation() &&
            if (roleplay == null) {
                state.messages.isEmpty() && !state.hasEarlierMessages
            } else {
                // 角色会话在用户首次发言前可能已包含开场白，按是否存在用户消息判定首轮。
                !hasPriorUserMessages
            }
        val canAutoTitleInitialTurn = isInitialTurn &&
            conversationId !in manuallyRenamedConversationIds &&
            conversationId !in autoGeneratedTitleIds &&
            (currentTitle.isNullOrBlank() || (roleplay != null && currentTitle == roleplay.characterName))
        val isEditingFirstTurnWithAutoTitle = editBoundary?.userMessageIndex == 0 &&
            roleplay == null &&
            conversationId !in manuallyRenamedConversationIds &&
            (currentTitle == oldAutoTitle || currentTitle.isNullOrBlank() || conversationId in autoGeneratedTitleIds)
        val title = when {
            isEditingFirstTurnWithAutoTitle -> nextAutoTitle
            canAutoTitleInitialTurn -> nextAutoTitle.ifBlank { roleplay?.characterName.orEmpty() }
            else -> currentTitle?.takeIf(String::isNotBlank) ?: nextAutoTitle
        }
        if (canAutoTitleInitialTurn || isEditingFirstTurnWithAutoTitle) {
            titleGenerationJobs.remove(conversationId)?.cancel()
            autoTitleAttemptedIds.remove(conversationId)
            autoGeneratedTitleIds.remove(conversationId)
            pendingAutoTitleFallbacks[conversationId] = title
        } else {
            pendingAutoTitleFallbacks.remove(conversationId)
        }

        conversationTitles = conversationTitles + (conversationId to title)
        if (selectedConversationId == conversationId) {
            conversationPaneState = conversationPaneState.copy(selectedConversationId = conversationId)
        }
        launchConversationRun(
            conversationId = conversationId,
            runId = runId,
            prompt = runtimePrompt,
            images = pendingImages,
            history = history,
            userHistoryMessage = userHistoryMessage,
            messages = messages,
            state = if (preserveCurrentDraft) {
                state.copy(
                    history = history,
                    journal = editBoundary?.journalPrefix ?: state.journal,
                    messageEdit = null,
                )
            } else {
                state.copy(
                    history = history,
                    journal = editBoundary?.journalPrefix ?: state.journal,
                    input = "",
                    pendingImages = emptyList(),
                    pendingFileReferences = emptyList(),
                    messageEdit = null,
                )
            },
            reasoningEffort = state.reasoningEffort,
            directives = directives,
        )
    }

    fun beginMessageEdit(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val savedInlineTokens = composerUiState.inlineTokens
        if (homeState.roleplay != null) {
            if (messageId !in homeState.roleplayMessages.links) return
            val content = when (val message = homeState.messages.firstOrNull { it.id == messageId }) {
                is UserMessageUi -> message.content
                is AgentMessageUi -> message.content
                else -> return
            }
            composerController.reset(initialText = content)
            updateCurrentConversation(homeState.copy(
                input = content, pendingImages = emptyList(), pendingFileReferences = emptyList(),
                messageEdit = MessageEditUiState(
                    targetMessageId = messageId,
                    previousInput = homeState.input,
                    previousImages = homeState.pendingImages,
                    previousFileReferences = homeState.pendingFileReferences,
                    hasLaterTurns = false,
                    preserveFollowingMessages = true,
                    previousInlineTokens = savedInlineTokens,
                ),
            ))
            return
        }
        val boundary = revisionBoundary(messageId) ?: return
        val images = boundary.userMessage.images.mapIndexed { index, dataUrl ->
            PendingImageUi(
                id = "edit-${boundary.userMessage.id}-$index",
                uri = dataUrl,
                dataUrl = dataUrl,
                mimeType = dataUrl.imageMimeType(),
            )
        }
        val parsedPrompt = AgentComposerMessageCodec.parse(boundary.userMessage.content)
        val (restoredInput, restoredTokens) = ComposerSubmissionResolver.restoreForEdit(parsedPrompt)
        val fileReferences = parsedPrompt.fileReferences.mapIndexed { index, reference ->
            PendingFileReferenceUi(
                id = "edit-${boundary.userMessage.id}-file-$index",
                reference = reference,
            )
        }
        composerController.reset(initialTokens = restoredTokens, initialText = restoredInput)
        updateCurrentConversation(
            homeState.copy(
                input = restoredInput,
                pendingImages = images,
                pendingFileReferences = fileReferences,
                messageEdit = MessageEditUiState(
                    targetMessageId = boundary.userMessage.id,
                    previousInput = homeState.input,
                    previousImages = homeState.pendingImages,
                    previousFileReferences = homeState.pendingFileReferences,
                    hasLaterTurns = boundary.laterTurnCount > 0,
                    previousInlineTokens = savedInlineTokens,
                ),
            )
        )
        if (boundary.contextWasCompacted) showCompactedRevisionNotice()
    }

    fun cancelMessageEdit() {
        val edit = homeState.messageEdit ?: return
        composerController.reset(initialTokens = edit.previousInlineTokens, initialText = edit.previousInput)
        updateCurrentConversation(
            homeState.copy(
                input = edit.previousInput,
                pendingImages = edit.previousImages,
                pendingFileReferences = edit.previousFileReferences,
                messageEdit = null,
            )
        )
    }

    fun messageRevisionImpact(messageId: String): MessageRevisionImpact? =
        if (homeState.roleplay != null && messageId.startsWith("greeting-")) MessageRevisionImpact(0)
        else revisionBoundary(messageId)?.let { boundary ->
            MessageRevisionImpact(laterTurnCount = boundary.laterTurnCount)
        }

    private fun revisionBoundary(messageId: String): AgentConversationRevisionReducer.Boundary? =
        AgentConversationRevisionReducer.boundary(homeState, messageId).also { boundary ->
            if (boundary == null && homeState.hasEarlierMessages) {
                Toast.makeText(appContext, R.string.conversation_load_turn_start, Toast.LENGTH_SHORT).show()
            }
        }

    /**
     * 删除单条消息（不动后面的轮次）。
     *
     * 与 [deleteMessageTurn] 的区别：那个按「用户轮次」整段截断，删用户消息会连带它后面的回答；
     * 这里只移除被点的那一条。
     */
    fun deleteSingleMessage(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val conversationId = selectedConversationId ?: return
        val revised = AgentConversationRevisionReducer.deleteSingle(homeState, messageId) ?: return
        if (revised.messages.isEmpty() && !revised.hasEarlierMessages) {
            titleGenerationJobs.remove(conversationId)?.cancel()
            pendingAutoTitleFallbacks.remove(conversationId)
            autoTitleAttemptedIds.remove(conversationId)
            autoGeneratedTitleIds.remove(conversationId)
            manuallyRenamedConversationIds.remove(conversationId)
            conversationsById = conversationsById - conversationId
            conversationTitles = conversationTitles - conversationId
            conversationUpdatedAt = conversationUpdatedAt - conversationId
            conversationProjectIds = conversationProjectIds - conversationId
            fileAttachmentOwnerVersion += 1
            currentDraftReasoningCustomized = false
            selectedConversationId = null
            homeState = emptyChatState(defaultReasoningEffort())
            refreshConversationModel()
            conversationPaneState = conversationPaneState.copy(selectedConversationId = null)
            refreshConversationSummaries()
            persistConversations()
            return
        }
        updateConversation(conversationId, revised)
        refreshConversationSummaries()
        persistConversations()
    }

    // ---- 会话分类 ----

    private fun conversationDao() = io.github.mangi.eta.data.db.EtaDatabase.get(appContext).conversationDao()

    /** 从库里重读分类与归属，再刷新侧栏。 */
    private fun reloadConversationCategories() {
        scope.launch {
            val dao = conversationDao()
            val categories = withContext(Dispatchers.IO) { runCatching { dao.categories() }.getOrDefault(emptyList()) }
            val index = withContext(Dispatchers.IO) {
                runCatching { dao.conversationIndex() }.getOrDefault(emptyList())
            }
            conversationCategoryList = categories
            conversationCategoryIds = index.mapNotNull { row ->
                row.categoryId?.takeIf { it.isNotBlank() }?.let { row.id to it }
            }.toMap()
            refreshConversationSummaries()
        }
    }

    fun createConversationCategory(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        scope.launch {
            val dao = conversationDao()
            withContext(Dispatchers.IO) {
                val order = runCatching { dao.maxCategorySortOrder() }.getOrDefault(0) + 1
                dao.upsertCategory(
                    io.github.mangi.eta.data.db.ConversationCategoryEntity(
                        id = "cat-" + UUID.randomUUID(),
                        name = trimmed,
                        sortOrder = order,
                        createdAt = System.currentTimeMillis(),
                    )
                )
            }
            reloadConversationCategories()
        }
    }

    fun renameConversationCategory(categoryId: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        scope.launch {
            val dao = conversationDao()
            withContext(Dispatchers.IO) {
                val existing = dao.categories().firstOrNull { it.id == categoryId } ?: return@withContext
                dao.upsertCategory(existing.copy(name = trimmed))
            }
            reloadConversationCategories()
        }
    }

    fun deleteConversationCategory(categoryId: String) {
        scope.launch {
            val dao = conversationDao()
            withContext(Dispatchers.IO) {
                dao.clearCategoryMembers(categoryId)
                dao.deleteCategory(categoryId)
            }
            if (conversationPaneState.categoryFilterId == categoryId) {
                conversationPaneState = conversationPaneState.copy(categoryFilterId = null)
            }
            reloadConversationCategories()
        }
    }

    fun moveConversationsToCategory(conversationIds: Collection<String>, categoryId: String?) {
        if (conversationIds.isEmpty()) return
        val target = categoryId?.takeIf { it.isNotBlank() }
        // 先更新内存再落库：侧栏在写库返回前就会刷新，不先置位会看到「移进去又弹回来」。
        conversationCategoryIds = if (target == null) {
            conversationCategoryIds - conversationIds.toSet()
        } else {
            conversationCategoryIds + conversationIds.associateWith { target }
        }
        refreshConversationSummaries()
        scope.launch {
            val dao = conversationDao()
            withContext(Dispatchers.IO) { dao.assignCategory(conversationIds.toList(), target) }
            reloadConversationCategories()
        }
    }

    /** 分类上移 / 下移：与相邻分类交换 sort_order。 */
    fun moveConversationCategory(categoryId: String, delta: Int) {
        scope.launch {
            val dao = conversationDao()
            withContext(Dispatchers.IO) {
                val ordered = dao.categories().sortedWith(compareBy({ it.sortOrder }, { it.createdAt }))
                val index = ordered.indexOfFirst { it.id == categoryId }
                if (index < 0) return@withContext
                val target = index + delta
                if (target !in ordered.indices) return@withContext
                val current = ordered[index]
                val neighbour = ordered[target]
                dao.updateCategoryOrder(current.id, neighbour.sortOrder)
                dao.updateCategoryOrder(neighbour.id, current.sortOrder)
            }
            reloadConversationCategories()
        }
    }

    /** 新建会话并预置分类：会话真正落库后自动归入该分类。 */
    fun createConversationInCategory(categoryId: String?) {
        pendingNewConversationCategoryId = categoryId?.takeIf { it.isNotBlank() }
        // 记下当前所有会话 id：之后只有「不在其中」的新会话才会被归入分类，
        // 避免点了分类 + 又切回旧会话发消息时把它误塞进这个分类。
        pendingNewConversationBaseIds = if (pendingNewConversationCategoryId == null) {
            emptySet()
        } else {
            conversationsById.keys.toSet()
        }
        createConversation()
    }

    fun setConversationCategoryFilter(categoryId: String?) {
        conversationPaneState = conversationPaneState.copy(categoryFilterId = categoryId)
        refreshConversationSummaries()
    }

    /** 批量删除：逐个走单条删除链路（运行中的会先停再删），最后统一刷新一次侧栏。 */
    fun deleteConversations(conversationIds: Collection<String>) {
        conversationIds.filter { it in conversationsById }.forEach { deleteConversation(it) }
        refreshConversationSummaries()
    }

    /** 新会话首次落库后，把它归入用户在「分类下新建」时选的分类。 */
    private suspend fun applyPendingCategoryIfNeeded(selected: String?) {
        val pending = pendingNewConversationCategoryId ?: return
        if (selected.isNullOrBlank()) return
        val baseIds = pendingNewConversationBaseIds
        if (selected in baseIds) {
            // 落库的是点「+」之前就存在的会话，不是这次新建的：丢掉 pending，别误归类。
            pendingNewConversationCategoryId = null
            pendingNewConversationBaseIds = emptySet()
            return
        }
        pendingNewConversationCategoryId = null
        pendingNewConversationBaseIds = emptySet()
        runCatching { conversationDao().assignCategory(listOf(selected), pending) }
        reloadConversationCategories()
    }

    // ---- 项目分组 ----

    fun createProject(
        name: String,
        instructions: String = "",
        workingDirKind: ProjectWorkingDirKind = ProjectWorkingDirKind.NONE,
        workingDirPath: String? = null,
        createDirIfMissing: Boolean = false,
        openAfterCreate: Boolean = true,
        moveConversationIds: Collection<String> = emptyList(),
        onCreated: (Project) -> Unit = {},
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return
        scope.launch {
            try {
                val created = ProjectRepository.create(
                    context = appContext,
                    name = cleanName,
                    instructions = instructions,
                    workingDirKind = workingDirKind,
                    workingDirPath = workingDirPath,
                    createDirIfMissing = createDirIfMissing,
                )
                withContext(Dispatchers.Main.immediate) {
                    projects = sortedProjects(projects.filterNot { it.id == created.id } + created)
                    if (moveConversationIds.isNotEmpty()) {
                        moveConversationsToProject(moveConversationIds, created.id)
                    } else {
                        refreshConversationSummaries()
                    }
                    if (openAfterCreate) createConversation(projectId = created.id)
                    onCreated(created)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.error("Create project failed: type=${failure.safeLogType()}")
                Toast.makeText(appContext, R.string.project_save_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun updateProject(project: Project, createDirIfMissing: Boolean = false) {
        if (project.name.trim().isEmpty()) return
        scope.launch {
            try {
                val updated = ProjectRepository.update(
                    context = appContext,
                    project = project,
                    createDirIfMissing = createDirIfMissing,
                )
                withContext(Dispatchers.Main.immediate) {
                    projects = sortedProjects(projects.map { if (it.id == updated.id) updated else it }
                        .let { if (it.any { p -> p.id == updated.id }) it else it + updated })
                    refreshConversationSummaries()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.error("Update project failed: type=${failure.safeLogType()}")
                Toast.makeText(appContext, R.string.project_save_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun deleteProject(projectId: String) {
        if (projects.none { it.id == projectId }) return
        scope.launch {
            try {
                ProjectRepository.deleteAndDetach(appContext, projectId)
                withContext(Dispatchers.Main.immediate) {
                    projects = projects.filterNot { it.id == projectId }
                    conversationProjectIds = conversationProjectIds.filterValues { it != projectId }
                    if (draftProjectId == projectId) draftProjectId = null
                    refreshConversationSummaries()
                    persistConversations()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.error("Delete project failed: type=${failure.safeLogType()}")
                Toast.makeText(appContext, R.string.project_delete_failed, Toast.LENGTH_LONG).show()
            }
        }
    }

    fun moveConversationsToProject(conversationIds: Collection<String>, projectId: String?) {
        val validTarget = projectId?.takeIf { id -> projects.any { it.id == id } }
        if (projectId != null && validTarget == null) return
        val targets = conversationIds.distinct().filter { it in conversationsById }
        if (targets.isEmpty()) return
        val updated = conversationProjectIds.toMutableMap()
        var changed = false
        targets.forEach { id ->
            val previous = updated[id]
            if (previous != validTarget) {
                if (validTarget == null) updated.remove(id) else updated[id] = validTarget
                changed = true
            }
        }
        if (!changed) return
        conversationProjectIds = updated
        if (validTarget != null) {
            val now = System.currentTimeMillis()
            projects = projects.map { if (it.id == validTarget) it.copy(updatedAt = now) else it }
            scope.launch(Dispatchers.IO) {
                try {
                    ProjectRepository.touch(appContext, validTarget, now)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Throwable) {
                    AndroidAgentLogger.warn("Touch project failed: type=${failure.safeLogType()}")
                }
            }
        }
        refreshConversationSummaries()
        persistConversations()
    }

    /** 侧栏项目排序：上移 / 下移一位，并持久化新的 sort_order。 */
    fun moveProject(projectId: String, delta: Int) {
        val ordered = sortedProjects(projects).toMutableList()
        val index = ordered.indexOfFirst { it.id == projectId }
        if (index < 0) return
        val target = index + delta
        if (target !in ordered.indices) return
        val current = ordered[index]
        ordered[index] = ordered[target]
        ordered[target] = current
        projects = ordered.mapIndexed { order, project -> project.copy(sortOrder = order) }
        refreshConversationSummaries()
        val ids = projects.map { it.id }
        scope.launch(Dispatchers.IO) {
            try {
                ProjectRepository.reorder(appContext, ids)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.warn("Reorder project failed: type=${failure.safeLogType()}")
            }
        }
    }

    private fun sortedProjects(list: List<Project>): List<Project> =
        list.sortedWith(compareBy({ it.sortOrder }, { -it.updatedAt }, { it.id }))

    fun deleteMessageTurn(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val conversationId = selectedConversationId ?: return
        if (homeState.roleplay != null && messageId.startsWith("greeting-")) {
            val originalId = homeState.roleplayMessages.links[messageId]?.transcriptMessageId ?: return
            val updated = homeState.copy(
                messages = homeState.messages.filterNot { it.id == messageId },
                journal = homeState.journal.filterNot { it.messageId == originalId },
                history = homeState.history.filterNot { it.messageId == originalId || it.contextSummary },
                roleplayMessages = homeState.roleplayMessages.copy(
                    links = homeState.roleplayMessages.links - messageId,
                    revisions = homeState.roleplayMessages.revisions - messageId,
                ),
            )
            val history = RoleplayConversationReducer.projectJournal(updated) ?: return
            updateConversation(conversationId, updated.copy(history = history))
            refreshConversationSummaries()
            persistConversations()
            return
        }
        if (revisionBoundary(messageId) == null) return
        val removed = AgentConversationRevisionReducer.deleteFromTurn(homeState, messageId) ?: return
        predictionJob?.cancel()
        val removedIds = homeState.messages.mapTo(mutableSetOf()) { it.id }.apply {
            removeAll(removed.messages.map { it.id }.toSet())
        }
        val revised = if (removed.roleplay == null) removed else removed.copy(roleplayMessages = removed.roleplayMessages.copy(
            links = removed.roleplayMessages.links.filterKeys { it !in removedIds },
            revisions = removed.roleplayMessages.revisions.filterKeys { it !in removedIds },
        ))
        if (revised.messages.isEmpty() && !revised.hasEarlierMessages) {
            titleGenerationJobs.remove(conversationId)?.cancel()
            pendingAutoTitleFallbacks.remove(conversationId)
            autoTitleAttemptedIds.remove(conversationId)
            autoGeneratedTitleIds.remove(conversationId)
            manuallyRenamedConversationIds.remove(conversationId)
            conversationsById = conversationsById - conversationId
            conversationTitles = conversationTitles - conversationId
            conversationUpdatedAt = conversationUpdatedAt - conversationId
            conversationProjectIds = conversationProjectIds - conversationId
            fileAttachmentOwnerVersion += 1
            currentDraftReasoningCustomized = false
            selectedConversationId = null
            homeState = emptyChatState(defaultReasoningEffort())
            refreshConversationModel()
            conversationPaneState = conversationPaneState.copy(selectedConversationId = null)
            refreshConversationSummaries()
            persistConversations()
            return
        }
        updateConversation(conversationId, revised.copy(inputPrediction = null))
        refreshConversationSummaries()
        persistConversations()
    }

    fun regenerateMessage(messageId: String) {
        if (homeState.isStreaming || homeState.messageEdit != null || isBranchingCurrentConversation) return
        val conversationId = selectedConversationId ?: return
        if (homeState.roleplay != null) {
            val target = homeState.messages.filterIsInstance<AgentMessageUi>().firstOrNull { it.id == messageId }
            if (target != null) {
                val prefix = RoleplayConversationReducer.rewriteHistory(homeState, messageId) ?: return
                val runId = "run-${UUID.randomUUID()}"
                launchConversationRun(
                    conversationId, runId, target.content, emptyList(), prefix, null, homeState.messages,
                    homeState.copy(roleplayMessages = homeState.roleplayMessages.copy(
                        pendingRewrites = homeState.roleplayMessages.pendingRewrites + (runId to messageId),
                    )), homeState.reasoningEffort, operation = AgentRuntimeWire.OP_REWRITE_REPLY,
                    rewriteTargetMessageId = messageId,
                )
                return
            }
        }
        val boundary = revisionBoundary(messageId) ?: return
        val images = boundary.userMessage.images.mapIndexed { index, dataUrl ->
            PendingImageUi(
                id = "regenerate-${boundary.userMessage.id}-$index",
                uri = dataUrl,
                dataUrl = dataUrl,
                mimeType = dataUrl.imageMimeType(),
            )
        }
        val runId = "run-${UUID.randomUUID()}"
        val userHistoryMessage = AgentModelClient.buildUserHistoryMessage(
            text = boundary.userMessage.content,
            images = images.toHistoryImages(),
        ).copy(messageId = boundary.userMessage.id)
        if (boundary.contextWasCompacted) showCompactedRevisionNotice()
        val keptMessages = homeState.messages.take(boundary.userMessageIndex + 1)
        val trimmedRoleplay = if (homeState.roleplay == null) {
            homeState.roleplayMessages
        } else {
            val keptIds = keptMessages.mapTo(HashSet()) { it.id }
            homeState.roleplayMessages.copy(
                links = homeState.roleplayMessages.links.filterKeys { it in keptIds },
                revisions = homeState.roleplayMessages.revisions.filterKeys { it in keptIds },
            )
        }
        launchConversationRun(
            conversationId = conversationId,
            runId = runId,
            prompt = boundary.userMessage.content,
            images = images,
            history = boundary.historyPrefix,
            userHistoryMessage = userHistoryMessage,
            messages = keptMessages,
            state = homeState.copy(
                history = boundary.historyPrefix,
                journal = boundary.journalPrefix,
                roleplayMessages = trimmedRoleplay,
            ),
            reasoningEffort = homeState.reasoningEffort,
        )
    }

    fun compactCurrentContext() {
        val conversationId = selectedConversationId ?: return
        if (isBranchingCurrentConversation || runStore.activeRunId(conversationId) != null || !homeState.canCompactContext || modelPickerState.isChanging) return
        launchConversationRun(
            conversationId = conversationId,
            runId = java.util.UUID.randomUUID().toString(),
            prompt = "", images = emptyList(), history = homeState.history,
            userHistoryMessage = null, messages = homeState.messages, state = homeState,
            reasoningEffort = homeState.reasoningEffort, operation = AgentRuntimeWire.OP_COMPACT,
        )
    }

    private fun launchConversationRun(
        conversationId: String,
        runId: String,
        prompt: String,
        images: List<PendingImageUi>,
        history: List<AgentModelClient.ConversationMessage>,
        userHistoryMessage: AgentModelClient.ConversationMessage?,
        messages: List<AgentChatMessageUi>,
        state: AgentChatHomeUiState,
        reasoningEffort: ReasoningEffort,
        operation: String = AgentRuntimeWire.OP_CHAT,
        rewriteTargetMessageId: String? = null,
        directives: AgentComposerDirectives = AgentComposerDirectives.EMPTY,
    ) {
        if (conversationId in pendingConversationDeletes || !runStore.register(runId, conversationId)) return
        if (conversationId == selectedConversationId) predictionJob?.cancel()
        // 发送即绑定：会话记住本轮实际使用的模型，回落到默认模型时也随之更新。
        val runModelId = state.effectiveModelId
        val runReasoningEffort = providers.enabledModel(runModelId)?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)?.normalize(reasoningEffort)
        } ?: ReasoningEffort.OFF

        updateConversation(
            conversationId,
            state.copy(
                modelId = runModelId,
                inputPrediction = null,
                isStreaming = true,
                history = if (operation == AgentRuntimeWire.OP_REWRITE_REPLY) state.history else history + listOfNotNull(userHistoryMessage),
                journal = state.journal.ifEmpty { state.history } + listOfNotNull(userHistoryMessage),
                isCompacting = operation == AgentRuntimeWire.OP_COMPACT,
                messages = messages,
                messageEdit = null,
            )
        )
        refreshConversationSummaries()
        val initialPersistence = persistConversations()

        val preparationJob = scope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
            // write-ahead：用户消息未提交前不把可能产生副作用的 run 交给 Runtime。
            if (!initialPersistence.await()) {
                withContext(Dispatchers.Main) {
                    applyRunResult(
                        runId,
                        AgentRuntimeWire.RunResult(
                            runId = runId,
                            ok = false,
                            content = "",
                            error = appContext.getString(R.string.conversation_persistence_failed),
                        )
                    )
                }
                return@launch
            }
            state.roleplay?.let { binding ->
                try {
                    CharacterRepository.initialize(appContext)
                    CharacterRepository.get(binding.characterId)?.let { profile ->
                        val updatedBinding = binding.copy(
                            cardSnapshotJson = CharacterCardCodec.encodeJson(profile.card),
                            characterName = profile.card.name, avatarPath = profile.avatarPath,
                            voiceId = profile.card.voiceId,
                            voiceProvider = profile.card.voiceProvider,
                        )
                        val saved = withContext(Dispatchers.Main) {
                            conversationsById[conversationId]?.let { current ->
                                updateConversation(conversationId, current.copy(roleplay = updatedBinding))
                            }
                            persistConversations()
                        }.await()
                        check(saved) { appContext.getString(R.string.ui_misc_character_save_failed) }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    AndroidAgentLogger.warnThrottled("character_run_prepare_failed") {
                        "Character preparation failed: type=${failure.safeLogType()}"
                    }
                    withContext(Dispatchers.Main) {
                        applyRunResult(runId, AgentRuntimeWire.RunResult(runId, false, "", appContext.getString(R.string.ui_misc_character_prepare_failed),
                            operation = operation, rewriteTargetMessageId = rewriteTargetMessageId))
                    }
                    return@launch
                }
            }
            val config = RuntimeConfigRepository.runtimeConfigFor(runModelId)?.copy(
                terminalTools = agentBooleanForUi(Prefs.Keys.AGENT_TERMINAL_TOOLS),
                browserTools = agentBooleanForUi(Prefs.Keys.AGENT_BROWSER_TOOLS),
                deviceDirectTools = agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_DIRECT_TOOLS),
                deviceSensitiveReadTools =
                    agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_SENSITIVE_READ_TOOLS),
                deviceSensitiveActionTools =
                    agentBooleanForUi(Prefs.Keys.AGENT_DEVICE_SENSITIVE_ACTION_TOOLS),
                subagentTools = agentBooleanForUi(Prefs.Keys.AGENT_SUBAGENT_ENABLED),
                thinkingEnabled = runReasoningEffort.enablesReasoning,
                reasoningEffort = runReasoningEffort,
            )
            if (config == null) {
                withContext(Dispatchers.Main) {
                    applyRunResult(
                        runId,
                        AgentRuntimeWire.RunResult(
                            runId = runId,
                            ok = false,
                            content = "",
                            error = appContext.getString(R.string.state_ui_please_configure_the_model_provider_and_model_fi_a36e15),
                        )
                    )
                }
                return@launch
            }
            val modelImages = images.map { p ->
                AgentModelClient.ModelImage(
                    reference = p.uri,
                    mimeType = p.mimeType,
                    bytes = 0,
                    source = "user_attach",
                )
            }
            if (withContext(Dispatchers.Main) { runStore.isStopRequested(runId) }) {
                withContext(Dispatchers.Main) {
                    applyRunResult(runId, AgentRuntimeWire.RunResult(runId, false, "", "已停止", operation = operation))
                }
                return@launch
            }
            val normalizedDirectives = directives.normalized()
            val handoffPayload = if (normalizedDirectives.isEmpty) {
                conversationId
            } else {
                AgentUiHandoffPayload(
                    conversationId = conversationId,
                    explicitSkillIds = normalizedDirectives.explicitSkillIds,
                    contextReferences = normalizedDirectives.contextReferences,
                ).toJson()
            }
            val outcome = runInterruptible {
                AgentRuntimeClient(appContext, AndroidAgentLogger).run(
                    request = AgentRuntimeWire.RunRequest(
                        operation = operation,
                        rewriteTargetMessageId = rewriteTargetMessageId,
                        chatOnly = state.chatOnly,
                        runId = runId,
                        prompt = prompt,
                        config = config,
                        images = modelImages,
                        history = history,
                        handoff = AgentRuntimeWire.EntryHandoff(
                            id = runId,
                            source = AgentRuntimeWire.AGENT_UI_HANDOFF_SOURCE,
                            payload = handoffPayload,
                        ),
                        explicitSkillIds = normalizedDirectives.explicitSkillIds,
                        contextReferences = normalizedDirectives.contextReferences,
                    ),
                    onEvent = { event -> enqueueRunEvent(runId, event) },
                )
            }
            if (outcome is AgentRuntimeClient.RunOutcome.Completed) {
                withContext(Dispatchers.Main) {
                    applyRunResult(runId, outcome.result, acknowledgeRuntimeResult = true)
                }
            }
        }
        runStore.observe(runId, preparationJob)
        if (!RootAccess.isGranted) {
            val leaseId = "prepare:$runId"
            val acquired = AgentExecutionService.acquire(appContext, leaseId) {
                scope.launch(Dispatchers.Main.immediate) {
                    if (runId in runStore.observedRunIds) stopRun(runId)
                }
            }
            if (!acquired) {
                preparationJob.cancel()
                applyRunResult(runId, AgentRuntimeWire.RunResult(
                    runId = runId,
                    ok = false,
                    content = "",
                    error = appContext.getString(R.string.capability_background_failed),
                ))
                return
            }
            preparationJob.invokeOnCompletion { AgentExecutionService.release(leaseId) }
        }
        preparationJob.start()
    }

    private fun List<PendingImageUi>.toHistoryImages(): List<AgentModelClient.ModelImage> =
        map { image ->
            AgentModelClient.ModelImage(
                reference = image.dataUrl,
                mimeType = image.mimeType,
                bytes = image.dataUrl.length,
                source = image.uri,
            )
        }

    private fun String.imageMimeType(): String =
        takeIf { startsWith("data:") }
            ?.substringAfter("data:")
            ?.substringBefore(';')
            ?.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"

    private fun String.defaultConversationTitle(): String =
        lineSequence().firstOrNull().orEmpty().trim().take(MAX_TITLE_CHARS)

    private fun defaultConversationTitle(
        request: String,
        references: List<AgentFileReference>,
        explicitSkills: List<AgentExplicitSkillInvocation> = emptyList(),
        contextReferences: List<AgentContextReference> = emptyList(),
    ): String = AgentComposerMessageCodec
        .titleSource(request, references, explicitSkills, contextReferences)
        .defaultConversationTitle()

    private fun String.defaultConversationTitleFromMessage(): String {
        val parsed = AgentComposerMessageCodec.parse(this)
        return defaultConversationTitle(parsed.request, parsed.fileReferences, parsed.explicitSkills)
    }

    private fun showCompactedRevisionNotice() {
        Toast.makeText(
            appContext,
            appContext.getString(R.string.state_ui_the_earlier_context_has_been_compressed_and_will_cf6c86),
            Toast.LENGTH_LONG,
        ).show()
    }

    fun attachImage(uri: String) {
        scope.launch(Dispatchers.IO) {
            try {
                val staged = AgentImageCodec.stageAttachment(
                    context = appContext,
                    value = uri,
                    source = "user_attach",
                )
                val image = when (staged) {
                    is AgentImageCodec.StageResult.Success -> staged.image
                    AgentImageCodec.StageResult.InsufficientStorage -> {
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.capability_import_insufficient_storage),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        return@launch
                    }
                    AgentImageCodec.StageResult.InvalidImage -> {
                        if (io.github.mangi.eta.ui.components.PhotoPickerFallback.isSystemPhotoPickerUri(uri) &&
                            io.github.mangi.eta.ui.components.PhotoPickerFallback.notify()
                        ) {
                            return@launch
                        }
                        withContext(Dispatchers.Main) {
                            Toast.makeText(
                                appContext,
                                appContext.getString(R.string.state_ui_unable_to_read_this_image_please_try_again_or_us_d94978),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        return@launch
                    }
                }
                val preview = AgentImageCodec.previewFromReference(appContext, image)
                if (preview == null) {
                    deleteStagedAttachmentIfLocal(image.reference)
                    if (io.github.mangi.eta.ui.components.PhotoPickerFallback.isSystemPhotoPickerUri(uri) &&
                        io.github.mangi.eta.ui.components.PhotoPickerFallback.notify()
                    ) {
                        return@launch
                    }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.state_ui_unable_to_read_this_image_please_try_again_or_us_d94978),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                    return@launch
                }
                val pending = PendingImageUi(
                    id = "img-${UUID.randomUUID()}",
                    // 后续发送直接对私有暂存文件开只读 fd 零拷贝传输，既脱离 Photo Picker URI 生命周期，
                    // 也不在 UI 堆内存中囤积整张原图的 Base64。
                    uri = image.reference,
                    dataUrl = preview.reference,
                    mimeType = image.mimeType,
                )
                withContext(Dispatchers.Main) {
                    updateCurrentConversation(homeState.copy(pendingImages = homeState.pendingImages + pending))
                }
            } finally {
                val selectedUri = Uri.parse(uri)
                if (selectedUri.scheme == ContentResolver.SCHEME_CONTENT) {
                    runCatching {
                        appContext.contentResolver.releasePersistableUriPermission(
                            selectedUri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                }
            }
        }
    }

    private fun deleteStagedAttachmentIfLocal(reference: String) {
        if (reference.startsWith("/")) {
            runCatching { File(reference).delete() }
        }
    }

    fun removePendingImage(id: String) {
        updateCurrentConversation(homeState.copy(pendingImages = homeState.pendingImages.filterNot { it.id == id }))
    }

    fun attachFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        resolveAndAttachFileReferences {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            uris.map { uri ->
                gateway.resolveDocumentUri(
                    uri = Uri.parse(uri),
                    expectedKind = AgentFileReferenceKind.File,
                )
            }
        }
    }

    fun attachFolder(uri: String) {
        resolveAndAttachFileReferences {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            listOf(
                gateway.resolveDocumentUri(
                    uri = Uri.parse(uri),
                    expectedKind = AgentFileReferenceKind.Directory,
                )
            )
        }
    }

    fun attachFilePath(path: String) {
        resolveAndAttachFileReferences {
            listOf(AgentFileReferenceGateway(AndroidAgentLogger).resolveAbsolutePath(path))
        }
    }

    fun removePendingFileReference(id: String) {
        updateCurrentConversation(
            homeState.copy(
                pendingFileReferences = homeState.pendingFileReferences.filterNot { it.id == id }
            )
        )
    }

    fun acceptSharedContent(request: IncomingShareRequest) {
        runCatching {
            MindPulseCoordinator.notifySessionActivityTail(appContext, selectedConversationId)
        }
        val canReuseCurrentDraft = homeState.isConversationLoaded &&
            homeState.roleplay == null &&
            selectedConversationId?.isReadOnlyExternalArchiveConversation() != true &&
            homeState.messages.isEmpty() &&
            !homeState.hasEarlierMessages &&
            !homeState.isStreaming &&
            !homeState.isCompacting &&
            homeState.messageEdit == null &&
            homeState.input.isBlank() &&
            homeState.pendingImages.isEmpty() &&
            homeState.pendingFileReferences.isEmpty() &&
            homeState.queuedMessages.isEmpty()
        if (!canReuseCurrentDraft) {
            createConversation()
        }
        request.text?.takeIf(String::isNotBlank)?.let { sharedText ->
            val mergedInput = when {
                homeState.input.isBlank() -> sharedText
                else -> homeState.input.trimEnd() + "\n" + sharedText
            }
            updateCurrentConversation(
                homeState.copy(
                    input = mergedInput,
                    inputSyncVersion = homeState.inputSyncVersion + 1,
                    focusInputOnSync = false,
                ),
                updateTimestamp = false,
            )
        }
        if (request.uris.isEmpty()) return
        val ownerVersion = fileAttachmentOwnerVersion
        scope.launch(Dispatchers.IO) {
            val gateway = AgentFileReferenceGateway(appContext, AndroidAgentLogger)
            val resolvedImages = mutableListOf<PendingImageUi>()
            val resolvedFileReferences = mutableListOf<AgentFileReference>()
            val failures = mutableListOf<AgentFileReferenceGateway.Error>()
            request.uris.forEach { rawUri ->
                val uri = Uri.parse(rawUri)
                if (isSharedImageCandidate(uri, request.mimeType, isSingleUri = request.uris.size == 1)) {
                    when (
                        val staged = AgentImageCodec.stageAttachment(
                            context = appContext,
                            value = rawUri,
                            source = "user_attach",
                        )
                    ) {
                        is AgentImageCodec.StageResult.Success -> {
                            val preview = AgentImageCodec.previewFromReference(appContext, staged.image)
                            if (preview != null) {
                                resolvedImages += PendingImageUi(
                                    id = "img-${UUID.randomUUID()}",
                                    uri = staged.image.reference,
                                    dataUrl = preview.reference,
                                    mimeType = staged.image.mimeType,
                                )
                                return@forEach
                            }
                            deleteStagedAttachmentIfLocal(staged.image.reference)
                        }
                        AgentImageCodec.StageResult.InsufficientStorage -> {
                            failures += AgentFileReferenceGateway.Error.InsufficientStorage
                            return@forEach
                        }
                        AgentImageCodec.StageResult.InvalidImage -> Unit
                    }
                }
                when (val resolution = resolveSharedFileUri(gateway, uri)) {
                    is AgentFileReferenceGateway.Resolution.Success -> resolvedFileReferences += resolution.reference
                    is AgentFileReferenceGateway.Resolution.Failure -> failures += resolution.error
                }
            }
            withContext(Dispatchers.Main) {
                if (ownerVersion != fileAttachmentOwnerVersion) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.state_ui_conversation_switched_selected_path_not_added_5bf91e),
                        Toast.LENGTH_SHORT,
                    ).show()
                    return@withContext
                }
                val existingPaths = homeState.pendingFileReferences
                    .mapTo(mutableSetOf()) { it.reference.absolutePath }
                val fileAdditions = resolvedFileReferences
                    .distinctBy { it.absolutePath }
                    .filter { existingPaths.add(it.absolutePath) }
                    .map { reference ->
                        PendingFileReferenceUi(
                            id = "file-${UUID.randomUUID()}",
                            reference = reference,
                        )
                    }
                if (resolvedImages.isNotEmpty() || fileAdditions.isNotEmpty()) {
                    updateCurrentConversation(
                        homeState.copy(
                            pendingImages = homeState.pendingImages + resolvedImages,
                            pendingFileReferences = homeState.pendingFileReferences + fileAdditions,
                        ),
                        updateTimestamp = false,
                    )
                }
                val addedCount = resolvedImages.size + fileAdditions.size
                val message = when {
                    failures.size == 1 && addedCount == 0 -> failures.single().userMessage
                    failures.isNotEmpty() -> appContext.resources.getQuantityString(
                        R.plurals.file_references_added_with_failures,
                        failures.size,
                        addedCount,
                        failures.size,
                    )
                    addedCount == 0 && resolvedFileReferences.isNotEmpty() ->
                        appContext.getString(R.string.state_ui_the_selected_path_has_been_added_42b432)
                    else -> null
                }
                if (message != null) {
                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun isSharedImageCandidate(
        uri: Uri,
        intentMimeType: String?,
        isSingleUri: Boolean,
    ): Boolean {
        val resolverType = if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
            runCatching { appContext.contentResolver.getType(uri) }.getOrNull()
        } else {
            null
        }
        if (resolverType != null && resolverType != "*/*" && resolverType != "application/octet-stream") {
            return resolverType.startsWith("image/", ignoreCase = true)
        }
        val path = uri.lastPathSegment ?: uri.path.orEmpty()
        val extension = path.substringAfterLast('.', "").lowercase()
        if (extension in SHARED_IMAGE_EXTENSIONS) return true
        return isSingleUri && intentMimeType?.startsWith("image/", ignoreCase = true) == true
    }

    private fun resolveSharedFileUri(
        gateway: AgentFileReferenceGateway,
        uri: Uri,
    ): AgentFileReferenceGateway.Resolution = when (uri.scheme) {
        ContentResolver.SCHEME_FILE -> gateway.resolveAbsolutePath(
            rawPath = uri.path.orEmpty(),
            expectedKind = AgentFileReferenceKind.File,
        )
        else -> gateway.resolveDocumentUri(
            uri = uri,
            expectedKind = AgentFileReferenceKind.File,
        )
    }

    private fun resolveAndAttachFileReferences(
        resolver: () -> List<AgentFileReferenceGateway.Resolution>,
    ) {
        val ownerVersion = fileAttachmentOwnerVersion
        scope.launch(Dispatchers.IO) {
            val resolutions = resolver()
            val references = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Success)?.reference
            }
            val failures = resolutions.mapNotNull { resolution ->
                (resolution as? AgentFileReferenceGateway.Resolution.Failure)?.error
            }
            withContext(Dispatchers.Main) {
                if (ownerVersion != fileAttachmentOwnerVersion) {
                    Toast.makeText(appContext, appContext.getString(R.string.state_ui_conversation_switched_selected_path_not_added_5bf91e), Toast.LENGTH_SHORT).show()
                    return@withContext
                }
                val existingPaths = homeState.pendingFileReferences
                    .mapTo(mutableSetOf()) { it.reference.absolutePath }
                val additions = references
                    .distinctBy { it.absolutePath }
                    .filter { existingPaths.add(it.absolutePath) }
                    .map { reference ->
                        PendingFileReferenceUi(
                            id = "file-${UUID.randomUUID()}",
                            reference = reference,
                        )
                    }
                if (additions.isNotEmpty()) {
                    updateCurrentConversation(
                        homeState.copy(
                            pendingFileReferences = homeState.pendingFileReferences + additions
                        )
                    )
                }
                val message = when {
                    failures.size == 1 && references.isEmpty() -> failures.single().userMessage
                    failures.isNotEmpty() -> appContext.resources.getQuantityString(
                        R.plurals.file_references_added_with_failures,
                        failures.size,
                        additions.size,
                        failures.size,
                    )
                    additions.isEmpty() -> appContext.getString(R.string.state_ui_the_selected_path_has_been_added_42b432)
                    else -> null
                }
                if (message != null) {
                    Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private val AgentFileReferenceGateway.Error.userMessage: String
        get() = when (this) {
            AgentFileReferenceGateway.Error.UnsupportedDocumentProvider ->
                appContext.getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.InvalidPath -> appContext.getString(R.string.state_ui_please_enter_a_valid_absolute_path_6afeb4)
            AgentFileReferenceGateway.Error.PathNotFound -> appContext.getString(R.string.state_ui_the_path_does_not_exist_or_is_no_longer_accessib_a9776e)
            AgentFileReferenceGateway.Error.UnsupportedFileType -> appContext.getString(R.string.state_ui_only_supports_normal_files_and_folders_4adea0)
            AgentFileReferenceGateway.Error.TypeMismatch -> appContext.getString(R.string.state_ui_the_selected_project_type_does_not_match_3a5c49)
            AgentFileReferenceGateway.Error.RootUnavailable -> appContext.getString(R.string.state_ui_root_is_not_available_and_the_path_cannot_be_ver_fc4c81)
            AgentFileReferenceGateway.Error.AccessDenied -> appContext.getString(R.string.capability_import_denied)
            AgentFileReferenceGateway.Error.ImportFailed -> appContext.getString(R.string.capability_import_failed)
            AgentFileReferenceGateway.Error.InsufficientStorage -> appContext.getString(R.string.capability_import_insufficient_storage)
            AgentFileReferenceGateway.Error.ValidationTimedOut -> appContext.getString(R.string.state_ui_path_verification_timed_out_please_try_again_703687)
        }

    fun stopCurrentRun() {
        val runId = runStore.activeRunId(selectedConversationId) ?: return
        stopRun(runId)
    }

    /** 暂停当前会话的运行。 */
    fun pauseCurrentRun() {
        val runId = runStore.activeRunId(selectedConversationId) ?: return
        // 本地立刻置位：服务端只在没有活跃动作时才回推 GuiControlChanged，
        // 工具执行期间等不到事件，按钮会一直停在暂停态导致无法再点。
        setRunPaused(runId, paused = true)
        scope.launch(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).pauseRun(runId)
        }
    }

    /** 继续被暂停的运行。 */
    fun resumeCurrentRun() {
        val runId = runStore.activeRunId(selectedConversationId) ?: return
        setRunPaused(runId, paused = false)
        scope.launch(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).resumeRun()
        }
    }

    /** 把暂停标记写到 run 所属会话的 UI 状态上。 */
    private fun setRunPaused(runId: String, paused: Boolean) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        if (state.isRunPaused == paused) return
        updateConversation(conversationId, state.copy(isRunPaused = paused), updateTimestamp = false)
    }

    private fun stopRun(runId: String) {
        conversationIdForRun(runId)?.let { id ->
            conversationsById[id]?.let { state ->
                val cleared = AgentMessageQueueReducer.clearInterruptFlags(state)
                if (cleared !== state) {
                    updateConversation(id, cleared, updateTimestamp = false)
                }
            }
        }
        requestCancelRun(runId, byUser = true)
    }

    private fun requestCancelRun(runId: String, byUser: Boolean = false) {
        if (!runStore.requestStop(runId, byUser)) return
        scope.launch(Dispatchers.IO) {
            AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
        }
    }

    private fun isReplyRewrite(runId: String): Boolean =
        conversationsById[conversationIdForRun(runId)]?.roleplayMessages?.pendingRewrites?.containsKey(runId) == true

    private fun restoreRunEvents(
        runId: String,
        events: List<AgentEvent>,
        replayEpochMs: Long? = null,
    ) {
        if (isReplyRewrite(runId)) return
        // 恢复是完整快照：先清除同一 run 的旧投影，再一次发布，避免历史增量重复追加
        // 或中途的 Running 状态使已结束的思考重新展开、播放动画。
        Snapshot.withMutableSnapshot {
            flushPendingRunDelta(runId)
            updateMessages(runId, updateTimestamp = false) { messages ->
                runMessageProjector.resetForReplay(
                    runId = runId,
                    messages = messages,
                    replaySupplementIndexes = events.filterIsInstance<AgentEvent.UserSupplementReceived>()
                        .filter { it.displayInUi }
                        .mapTo(mutableSetOf()) { it.index },
                )
            }
            events.forEach { event ->
                applyRunEvent(runId, event, persistSupplement = false, replayEpochMs = replayEpochMs)
            }
        }
    }

    private fun enqueueRunEvent(runId: String, event: AgentEvent) {
        runStore.enqueue(runId, event)
    }

    private fun flushPendingRunDelta(runId: String) {
        runStore.flush(runId)
    }

    private fun applyRunEvent(
        runId: String,
        event: AgentEvent,
        persistSupplement: Boolean = true,
        replayEpochMs: Long? = null,
    ) {
        if (isReplyRewrite(runId)) {
            if (event is AgentEvent.RunStarted && runStore.isStopRequested(runId)) scope.launch(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
            }
            return
        }
        when (event) {
            is AgentEvent.GuiControlChanged -> {
                runStore.updateGuiStatus(runId, event.status)
                refreshConversationSummaries()
            }
            is AgentEvent.UserSupplementReceived -> if (event.displayInUi) {
                insertSupplementMessage(runId, event.index, event.text, persist = persistSupplement)
            }
            is AgentEvent.RunStarted -> if (runStore.isStopRequested(runId)) scope.launch(Dispatchers.IO) {
                AgentRuntimeClient(appContext, AndroidAgentLogger).cancelRun(runId)
            }
            // 流式增量与 Subagent 过程快照只刷新消息，不推进会话时间戳，也不重算侧栏摘要；其余可见变化两者都更新。
            is AgentEvent.AssistantBlockDelta,
            is AgentEvent.SubagentProgress,
            -> updateMessages(runId, updateTimestamp = false) { messages ->
                runMessageProjector.applyEvent(runId, event, messages, replayEpochMs = replayEpochMs)
            }
            else -> if (updateMessages(runId, updateTimestamp = false) { messages ->
                runMessageProjector.applyEvent(runId, event, messages, replayEpochMs = replayEpochMs)
            }) refreshConversationSummaries()
        }
    }

    /** 引用态结果只带 runId；从终态 outbox 取回含 contextSnapshot 的完整结果再应用，失败保留 checkpoint 不确认。 */
    private fun resolveStubRunResult(runId: String): AgentRuntimeWire.RunResult? =
        runCatching {
            AgentRuntimeResultStore.list(appContext)
                .firstOrNull { it.result.runId.ifBlank { it.handoff.id } == runId }
                ?.result
                ?.takeIf { it.contextSnapshotRef.isBlank() }
        }.getOrNull()

    private fun applyRunResult(
        runId: String,
        rawResult: AgentRuntimeWire.RunResult,
        acknowledgeRuntimeResult: Boolean = false,
    ) {
        val result = if (rawResult.contextSnapshotRef.isBlank()) rawResult else {
            resolveStubRunResult(runId) ?: run {
                AndroidAgentLogger.warn("Agent run result stub unresolved, keep checkpoint: runId=$runId")
                if (runStore.beginSettlement(runId)) {
                    setConversationStreaming(runId, false)
                    runStore.remove(runId)
                    refreshConversationSummaries()
                }
                return
            }
        }
        flushPendingRunDelta(runId)
        val completedConversationId = conversationIdForRun(runId) ?: return
        if (!runStore.beginSettlement(runId)) return
        val explicitlyStoppedByUser = runStore.wasStoppedByUser(runId)
        val rewriting = result.operation == AgentRuntimeWire.OP_REWRITE_REPLY || isReplyRewrite(runId)
        if (rewriting) {
            val conversationId = conversationIdForRun(runId)
            val existing = conversationsById[conversationId]
            if (conversationId != null && existing != null && result.contextSnapshotRef.isBlank()) {
                updateConversation(conversationId, RoleplayConversationReducer.applyRewrite(existing, runId, result).copy(isStreaming = true))
            }
            runMessageProjector.clearRun(runId)
            refreshConversationSummaries()
            persistRunResult(runId, completedConversationId, result, acknowledgeRuntimeResult,
                explicitlyStoppedByUser, resumeQueue = false)
            return
        }
        val compactionErrorDetail = if (isStoppedResultError(result.error)) {
            appContext.getString(R.string.ui_misc_compaction_stopped)
        } else {
            result.error
        }
        updateRunTrace(runId) { messages ->
            runMessageProjector.finishContextCompaction(runId,
                runMessageProjector.finalizeRun(runId, messages),
                if (result.ok) {
                    appContext.getString(R.string.ui_misc_compaction_completed)
                } else {
                    compactionErrorDetail ?: appContext.getString(R.string.ui_misc_compaction_stopped)
                })
        }
        applyConversationHistoryResult(runId, result.transcript, result.contextSnapshot, !result.ok || result.contextSnapshot != null)
        when {
            result.operation == AgentRuntimeWire.OP_COMPACT ||
                conversationsById[conversationIdForRun(runId)]?.isCompacting == true -> updateMessages(runId, updateTimestamp = false) { messages ->
                    AgentRunMessageProjector.mergeCompactionResultNotice(
                        runId = runId,
                        messages = messages,
                        ok = result.ok,
                        detail = if (result.ok) {
                            appContext.getString(R.string.ui_misc_compaction_completed)
                        } else {
                            compactionErrorDetail ?: appContext.getString(R.string.ui_misc_compaction_failed)
                        },
                    )
                }
            else -> {
                val notice = when {
                    result.ok && result.content.isNotBlank() -> null
                    result.ok -> SystemNoticeCode.EmptyResult
                    isStoppedResultError(result.error) ->
                        SystemNoticeCode.Stopped
                    else -> SystemNoticeCode.RuntimeFailed
                }
                updateMessages(runId, updateTimestamp = false) { messages ->
                    AgentRunMessageProjector.applyResult(
                        runId, messages, result.content, notice,
                        detail = result.error.takeIf { notice == SystemNoticeCode.RuntimeFailed },
                    )
                }
            }
        }
        conversationIdForRun(runId)?.let { id -> conversationsById[id]?.let {
            updateConversation(id, RoleplayConversationReducer.linkRun(it, runId))
        } }
        recordTokenUsage(completedConversationId)
        runMessageProjector.clearRun(runId)
        refreshConversationSummaries()
        persistRunResult(runId, completedConversationId, result, acknowledgeRuntimeResult,
            explicitlyStoppedByUser, resumeQueue = true)
    }

    /** 把刚结束的一轮会话的消息用量记进 Token 账本（entry_key 幂等，重放不会重复计）。 */
    private fun recordTokenUsage(conversationId: String) {
        val conversation = conversationsById[conversationId] ?: return
        val resolved = providers.enabledModel(conversation.modelId)
            ?: providers.enabledModel(modelPickerState.selectedModel?.id)
        val fallbackProvider = resolved?.provider ?: providers.firstOrNull { p ->
            p.models.any { it.id == conversation.modelId || it.modelId == conversation.modelId }
        }
        val fallbackModel = resolved?.model ?: fallbackProvider?.models?.firstOrNull {
            it.id == conversation.modelId || it.modelId == conversation.modelId
        }
        val providerId = fallbackProvider?.id.orEmpty()
        val providerName = fallbackProvider?.name.orEmpty()
        val modelId = fallbackModel?.modelId?.ifBlank { fallbackModel.id } ?: conversation.modelId.orEmpty()
        val modelName = fallbackModel?.displayName?.ifBlank { fallbackModel.modelId } ?: modelId
        val snapshotMessages = conversation.messages
        val conversationTitle = conversationTitles[conversationId].orEmpty()
        scope.launch(Dispatchers.IO) {
            runCatching {
                TokenUsageRepository.recordMessages(
                    context = appContext,
                    conversationId = conversationId,
                    conversationTitle = conversationTitle,
                    providerId = providerId,
                    providerName = providerName,
                    modelId = modelId,
                    modelName = modelName,
                    messages = snapshotMessages,
                )
            }.onFailure { throwable ->
                if (throwable is CancellationException) throw throwable
            }
        }
    }

    private fun isStoppedResultError(error: String?): Boolean {
        if (error.isNullOrBlank()) return false
        return error == LEGACY_STOPPED_ERROR ||
            error == SYNTHETIC_STATUS_STOPPED ||
            error == "Stopped" ||
            error == appContext.getString(R.string.runtime_err_stopped)
    }

    private fun persistRunResult(
        runId: String,
        conversationId: String,
        result: AgentRuntimeWire.RunResult,
        acknowledgeRuntimeResult: Boolean,
        explicitlyStoppedByUser: Boolean,
        resumeQueue: Boolean,
    ) {
        var acknowledged = !acknowledgeRuntimeResult
        val saved = persistConversations(
            onSaved = if (acknowledgeRuntimeResult && result.contextSnapshotRef.isBlank()) {
                {
                    acknowledged = AgentRuntimeClient(appContext, AndroidAgentLogger).ackResult(runId)
                }
            } else {
                null
            }
        )
        scope.launch {
            val resultSaved = saved.await() && result.contextSnapshotRef.isBlank()
            val stoppedDuringSettlement = runStore.wasStoppedByUser(runId)
            setConversationStreaming(runId, false)
            runStore.remove(runId)
            refreshConversationSummaries()
            if (conversationId in pendingConversationDeletes) {
                if (resultSaved && acknowledged) {
                    deleteSettledConversation(conversationId)
                } else {
                    abortPendingConversationDelete(conversationId)
                }
                return@launch
            }
            if (!resultSaved || !resumeQueue || runStore.activeRunId(conversationId) != null) return@launch
            val completedChat = acknowledgeRuntimeResult && result.operation == AgentRuntimeWire.OP_CHAT && result.ok
            if (completedChat) {
                if (result.content.isNotBlank()) {
                    maybeGenerateConversationTitle(conversationId, result.content)
                }
                if (conversationsById[conversationId]?.roleplay == null) {
                    runCatching {
                        MindPulseCoordinator.notifySessionActivityTail(appContext, conversationId)
                    }
                }
            }
            val finishedState = conversationsById[conversationId]
            val stoppedByUser = explicitlyStoppedByUser || stoppedDuringSettlement ||
                (!result.ok && isStoppedResultError(result.error))
            if (finishedState != null && finishedState.queuedMessages.isNotEmpty()) {
                val (afterPopState, nextQueued) = AgentMessageQueueReducer.pollNextToSendAfterRun(
                    state = finishedState,
                    stoppedByUser = stoppedByUser,
                )
                updateConversation(conversationId, afterPopState, updateTimestamp = false)
                if (nextQueued != null) {
                    dispatchQueuedMessage(conversationId, nextQueued)
                }
            } else if (completedChat && !stoppedByUser && result.content.isNotBlank()) {
                maybePredictInput(conversationId, runId, result.content)
            }
        }
    }

    private fun maybePredictInput(conversationId: String, runId: String, reply: String) {
        val settings = predictionSettings
        if (settings == null) {
            AndroidAgentLogger.info("input_prediction skip reason=settings_null")
            return
        }
        if (!settings.enabled) {
            AndroidAgentLogger.info("input_prediction skip reason=disabled")
            return
        }
        if (conversationId != predictionTarget) {
            AndroidAgentLogger.info(
                "input_prediction skip reason=target_mismatch conv=${conversationId.take(8)} target=${predictionTarget?.take(8)}"
            )
            return
        }
        if (conversationId != selectedConversationId) {
            AndroidAgentLogger.info(
                "input_prediction skip reason=not_selected conv=${conversationId.take(8)} selected=${selectedConversationId?.take(8)}"
            )
            return
        }
        if (conversationId.isReadOnlyExternalArchiveConversation()) {
            AndroidAgentLogger.info("input_prediction skip reason=readonly_archive conv=${conversationId.take(8)}")
            return
        }
        val state = conversationsById[conversationId]
        if (state == null) {
            AndroidAgentLogger.info("input_prediction skip reason=state_null conv=${conversationId.take(8)}")
            return
        }
        if (state.messageEdit != null) {
            AndroidAgentLogger.info("input_prediction skip reason=edit conv=${conversationId.take(8)}")
            return
        }
        if (state.pendingImages.isNotEmpty() || state.pendingFileReferences.isNotEmpty()) {
            AndroidAgentLogger.info(
                "input_prediction skip reason=pending_attachments conv=${conversationId.take(8)} images=${state.pendingImages.size} files=${state.pendingFileReferences.size}"
            )
            return
        }

        predictionJob = scope.launch {
            val suggestion = try {
                val config = RuntimeConfigRepository.inputPredictionConfig(
                    settings, state.modelId, state.reasoningEffort,
                )
                if (config == null) {
                    AndroidAgentLogger.info(
                        "input_prediction skip reason=config_null model=${state.modelId} effort=${state.reasoningEffort}"
                    )
                    return@launch
                }
                AndroidAgentLogger.info("input_prediction start model=${config.model} provider=${config.providerId} window=${config.knownContextWindow} maxOut=${config.knownMaxOutputTokens}")
                val userMessages = state.messages.filterIsInstance<UserMessageUi>()
                    .associateTo(mutableMapOf()) { it.id to it.content }
                if (state.hasEarlierMessages) {
                    val missingIds = state.history.mapNotNullTo(mutableSetOf()) { item ->
                        item.messageId.takeIf { item.role == "user" && it.isNotBlank() && it !in userMessages }
                    }
                    if (missingIds.isNotEmpty()) {
                        userMessages.putAll(AgentConversationStore.loadMessageContents(appContext, conversationId, missingIds))
                    }
                }
                predictionGenerator.generate(config, state.history, reply, userMessages) ?: return@launch
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                AndroidAgentLogger.warn("Input prediction failed: type=${failure.safeLogType()} message=${failure.message.orEmpty().replace('\n', ' ').take(300)} stack=${failure.safeStackTrace().replace('\n', ' ').take(700)}")
                return@launch
            }
            val current = conversationsById[conversationId] ?: return@launch
            val appliedLast = current.appliedRuntimeRunIds.lastOrNull()
            if (conversationId == selectedConversationId && conversationId == predictionTarget &&
                appliedLast == runId && !current.isStreaming
            ) {
                updateConversation(conversationId, current.copy(inputPrediction = suggestion), updateTimestamp = false)
                AndroidAgentLogger.info("input_prediction ok suggestion_len=${suggestion.length}")
            } else {
                AndroidAgentLogger.info(
                    "input_prediction skip reason=gate appliedLast=${appliedLast?.take(8)} runId=${runId.take(8)} streaming=${current.isStreaming}"
                )
            }
        }
    }

    internal fun maybeGenerateConversationTitle(
        conversationId: String,
        assistantReply: String,
    ) {
        if (conversationId in pendingConversationDeletes ||
            conversationId in manuallyRenamedConversationIds ||
            conversationId.isReadOnlyExternalArchiveConversation()
        ) {
            pendingAutoTitleFallbacks.remove(conversationId)
            return
        }
        val state = conversationsById[conversationId] ?: return
        // 消费首轮待生成标记，避免生成失败或关闭开关时在后续轮次反复触发改写。
        val pendingFallback = pendingAutoTitleFallbacks.remove(conversationId)
        val users = state.messages.filterIsInstance<UserMessageUi>()
        val expectedFallback = pendingFallback ?: run {
            if (state.hasEarlierMessages ||
                users.size != 1 ||
                conversationId in autoTitleAttemptedIds ||
                conversationId in autoGeneratedTitleIds
            ) {
                return@run null
            }
            users.first().content.defaultConversationTitleFromMessage()
                .ifBlank { state.roleplay?.characterName.orEmpty() }
        } ?: return
        val currentTitle = conversationTitles[conversationId].orEmpty()
        if (currentTitle != expectedFallback && currentTitle.isNotBlank()) return
        autoTitleAttemptedIds.add(conversationId)
        val firstUserPrompt = users.firstOrNull()?.content.orEmpty()
        val conversationModelId = state.modelId
        titleGenerationJobs.remove(conversationId)?.cancel()
        val job = scope.launch {
            val generatedTitle = try {
                titleGenerator.generate(
                    userPrompt = firstUserPrompt,
                    assistantReply = assistantReply,
                    conversationModelId = conversationModelId,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                AndroidAgentLogger.warnThrottled("auto_conversation_title_failed") {
                    "Auto conversation title generation failed: type=${failure.safeLogType()}"
                }
                null
            }
            if (generatedTitle.isNullOrBlank()) return@launch
            if (conversationId !in conversationsById ||
                conversationId in pendingConversationDeletes ||
                conversationId in manuallyRenamedConversationIds
            ) {
                return@launch
            }
            val latestTitle = conversationTitles[conversationId].orEmpty()
            if (latestTitle != expectedFallback && latestTitle.isNotBlank()) return@launch
            autoGeneratedTitleIds.add(conversationId)
            conversationTitles = conversationTitles + (conversationId to generatedTitle)
            refreshConversationSummaries()
            persistConversations()
        }
        titleGenerationJobs[conversationId] = job
        job.invokeOnCompletion {
            if (titleGenerationJobs[conversationId] === job) {
                titleGenerationJobs.remove(conversationId)
            }
        }
    }

    private fun updateRunTrace(
        runId: String,
        transform: (List<AgentChatMessageUi>) -> List<AgentChatMessageUi>,
    ) {
        if (updateMessages(runId, updateTimestamp = false, transform = transform)) refreshConversationSummaries()
    }

    private fun insertSupplementMessage(
        runId: String,
        index: Int,
        text: String,
        images: List<String> = emptyList(),
        persist: Boolean = true,
    ) {
        updateMessages(runId) { messages ->
            val id = AgentPendingResultRecovery.supplementMessageId(runId, index)
            val existing = messages.firstOrNull { it.id == id }
            when {
                existing == null -> messages + UserMessageUi(
                    id = id,
                    content = text,
                    images = images,
                    createdAtMillis = System.currentTimeMillis(),
                )
                // 事件先到时只带文字：等客户端拿到回执把图片补上，避免气泡缺图。
                existing is UserMessageUi && images.isNotEmpty() && existing.images.isEmpty() ->
                    messages.map { if (it.id == id) existing.copy(images = images) else it }
                else -> messages
            }
        }
        refreshConversationSummaries()
        if (persist) persistConversations()
    }

    private fun updateMessages(
        runId: String,
        updateTimestamp: Boolean = true,
        transform: (List<AgentChatMessageUi>) -> List<AgentChatMessageUi>,
    ): Boolean {
        val conversationId = conversationIdForRun(runId) ?: return false
        val state = conversationsById[conversationId] ?: return false
        val messages = transform(state.messages)
        // 投影对无可见变化的事件返回原列表；此时不推进会话时间戳，避免请求开始、轮次开始等事件改变排序。
        if (messages === state.messages) return false
        updateConversation(
            conversationId = conversationId,
            state = state.copy(messages = messages),
            updateTimestamp = updateTimestamp,
        )
        return true
    }

    private fun applyConversationHistoryResult(
        runId: String,
        additions: List<AgentModelClient.ConversationMessage>,
        snapshot: AgentContextSnapshot? = null,
        retainPendingSupplements: Boolean = snapshot != null,
    ) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        val outcome = AgentRuntimeHistoryReducer.apply(state, runId, additions, snapshot, retainPendingSupplements)
        if (!outcome.alreadyApplied) updateConversation(conversationId, outcome.state)
    }

    private fun updateCurrentConversation(
        state: AgentChatHomeUiState,
        updateTimestamp: Boolean = true,
    ) {
        val conversationId = selectedConversationId
        if (conversationId == null) {
            homeState = decorateWithProactiveState(null, state)
        } else {
            updateConversation(conversationId, state, updateTimestamp = updateTimestamp)
        }
    }

    private fun moveCurrentDraftToNewConversation() {
        val draft = homeState
        selectedConversationId = null
        currentDraftReasoningCustomized = draft.reasoningEffort != defaultReasoningEffort()
        homeState = decorateWithProactiveState(
            conversationId = null,
            state = emptyChatState(defaultReasoningEffort()).copy(
                input = draft.input,
                thinkingEnabled = draft.reasoningEffort.enablesReasoning,
                reasoningEffort = draft.reasoningEffort,
                availableReasoningEfforts = currentReasoningCapabilities?.selectableEfforts.orEmpty(),
                pendingImages = draft.pendingImages,
                pendingFileReferences = draft.pendingFileReferences,
                modelId = draft.modelId,
            ),
        )
        conversationPaneState = conversationPaneState.copy(selectedConversationId = null)
    }

    private fun updateConversation(
        conversationId: String,
        state: AgentChatHomeUiState,
        updateTimestamp: Boolean = true,
    ) {
        val decorated = decorateWithProactiveState(conversationId, state)
        conversationsById = conversationsById + (conversationId to decorated)
        if (updateTimestamp) {
            conversationUpdatedAt = conversationUpdatedAt + (conversationId to System.currentTimeMillis())
        }
        if (conversationId == selectedConversationId) {
            homeState = decorated
        }
    }

    private fun setConversationStreaming(runId: String, isStreaming: Boolean) {
        val conversationId = conversationIdForRun(runId) ?: return
        val state = conversationsById[conversationId] ?: return
        updateConversation(conversationId, state.copy(isStreaming = isStreaming, isCompacting = state.isCompacting && isStreaming), updateTimestamp = false)
    }

    private fun conversationIdForRun(runId: String): String? = runStore.conversationId(runId)

    private fun conversationStateForRun(runId: String): AgentChatHomeUiState {
        val conversationId = conversationIdForRun(runId) ?: return emptyChatState(defaultReasoningEffort())
        return conversationsById[conversationId] ?: emptyChatState(defaultReasoningEffort())
    }

    private fun refreshConversationSummaries() {
        val summaries = conversationsById.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, AgentChatHomeUiState>> { (id, _) ->
                    id in conversationPinnedIds
                }.thenByDescending { (id, _) ->
                    conversationUpdatedAt[id] ?: 0L
                }.thenBy { (id, _) -> id }
            )
            .map { (id, state) ->
                val lastMessage = state.messages.lastOrNull()
                ConversationSummaryUi(
                    id = id,
                    title = conversationTitles[id].orEmpty().ifBlank {
                        appContext.getString(R.string.conversation_unnamed)
                    },
                    preview = when (lastMessage) {
                        is UserMessageUi -> AgentFileReferencePromptCodec
                            .parse(lastMessage.content)
                            .let { parsed ->
                                AgentFileReferencePolicy.titleSource(
                                    request = parsed.request,
                                    references = parsed.references,
                                )
                            }
                        is AgentMessageUi -> lastMessage.content.ifBlank {
                            appContext.getString(R.string.conversation_preview_reasoning)
                        }
                        is SystemNoticeMessageUi -> noticeText(lastMessage.code)
                        is ThinkingMessageUi -> appContext.getString(R.string.conversation_preview_reasoning)
                        is ToolActivityMessageUi -> appContext.getString(
                            R.string.conversation_preview_tool_call,
                            lastMessage.toolName,
                        )
                        else -> appContext.getString(R.string.conversation_preview_empty)
                    }.take(MAX_PREVIEW_CHARS),
                    timeLabel = if (state.isStreaming) {
                        appContext.getString(R.string.time_now)
                    } else {
                        conversationUpdatedAt[id]?.let { timestamp ->
                            ConversationTimeLabels.label(
                                timestampMillis = timestamp,
                                locale = appContext.resources.configuration.locales[0],
                                use24HourClock = DateFormat.is24HourFormat(appContext),
                                yesterdayLabel = appContext.getString(R.string.time_yesterday),
                                recentLabel = appContext.getString(R.string.time_recent),
                            )
                        } ?: appContext.getString(R.string.time_recent)
                    },
                    updatedAtMillis = conversationUpdatedAt[id] ?: 0L,
                    mode = ConversationModeUi.Chat,
                    isPinned = id in conversationPinnedIds,
                    categoryId = conversationCategoryIds[id],
                    projectId = conversationProjectIds[id],
                    projectName = conversationProjectIds[id]?.let { pid -> projects.firstOrNull { it.id == pid }?.name },
                    characterName = state.roleplay?.characterName ?: state.conversationCharacterName,
                    characterAvatarPath = state.roleplay?.avatarPath ?: state.conversationCharacterAvatarPath,
                    isActiveRun = state.isStreaming,
                    runStatus = when (runStore.guiStatus(id)) {
                        GuiControlStatus.Waiting -> appContext.getString(R.string.run_waiting_for_gui)
                        GuiControlStatus.UserPaused -> appContext.getString(R.string.run_gui_user_paused)
                        else -> null
                    },
                )
            }
        val query = conversationPaneState.searchQuery.trim()
        // 侧栏改成「分类分组」后不再有筛选态：分类只决定分组，不隐藏会话。
        val summariesInFilter = summaries
        val conversationCounts = conversationProjectIds.values.groupingBy { it }.eachCount()
        conversationPaneState = conversationPaneState.copy(
            selectedConversationId = selectedConversationId,
            categoryFilterId = null,
            activeProjectId = currentConversationProject?.id,
            proactiveDispatches = latestUnreadProactiveDispatches.take(3),
            onOpenProactiveDispatch = onOpenProactiveDispatchFromPane,
            onDismissProactiveDispatch = onDismissProactiveDispatchFromPane,
            projects = projects.map { project ->
                ProjectSummaryUi(
                    id = project.id,
                    name = project.name,
                    workingDirLabel = project.displayWorkingDirLabel(),
                    hasInstructions = project.instructions.isNotBlank(),
                    conversationCount = conversationCounts[project.id] ?: 0,
                )
            },
            categories = emptyList(),
            conversations = if (query.isBlank()) {
                summariesInFilter
            } else {
                contentMatchCache.keys.retainAll(conversationsById.keys)
                summariesInFilter.filter { summary ->
                    summary.title.contains(query, ignoreCase = true) ||
                        summary.characterName?.contains(query, ignoreCase = true) == true ||
                        summary.projectName?.contains(query, ignoreCase = true) == true ||
                        summary.preview.contains(query, ignoreCase = true) ||
                        summary.id in persistedSearchMatches || conversationContentMatches(summary.id, query)
                }
            },
        )
    }

    // 内容匹配按（查询词, 会话状态引用）缓存：刷新摘要时未变化的会话不重复全文扫描。
    private val contentMatchCache = mutableMapOf<String, ContentMatchCacheEntry>()
    private fun observeMindProactiveState() {
        scope.launch(Dispatchers.IO) {
            runCatching {
                SettingsDataStore.init(appContext)
                MindPulseCoordinator.initialize(appContext)
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("mind_ui_init_failed") {
                    "Mind proactive UI init failed: type=${throwable.safeLogType()}"
                }
            }
            val dao = runCatching { EtaDatabase.get(appContext).mindDao() }.getOrNull() ?: return@launch
            val settingsFlow = runCatching { SettingsDataStore.mindSettingsFlow() }.getOrNull() ?: return@launch
            combine(
                settingsFlow,
                dao.observeUnreadDispatches(limit = 10),
                dao.observeRecentDispatches(limit = 60),
                MindVaultRepository.pulseRunState,
            ) { settings, unreadEntities, recentEntities, _ ->
                projectMindProactiveSnapshot(settings, unreadEntities, recentEntities)
            }.collectLatest { snapshot ->
                withContext(Dispatchers.Main.immediate) {
                    applyMindProactiveSnapshot(snapshot)
                }
            }
        }
    }

    private data class MindProactiveSnapshot(
        val unreadDispatches: List<ProactiveDispatchUi>,
        val focusOverview: QuietDeskFocusOverviewUi,
        val dispatchesById: Map<String, MindProactiveDispatchEntity>,
        val dispatchesByConversationId: Map<String, MindProactiveDispatchEntity>,
    )

    private fun projectMindProactiveSnapshot(
        settings: MindSettings,
        unreadEntities: List<MindProactiveDispatchEntity>,
        recentEntities: List<MindProactiveDispatchEntity>,
    ): MindProactiveSnapshot {
        val byId = LinkedHashMap<String, MindProactiveDispatchEntity>()
        val byConvId = LinkedHashMap<String, MindProactiveDispatchEntity>()
        recentEntities.forEach { entity ->
            byId[entity.id] = entity
            resolveDispatchTargetConversationId(entity)?.let { convId ->
                byConvId.putIfAbsent(convId, entity)
            }
            entity.conversationId?.takeIf { it.isNotBlank() }?.let { convId ->
                byConvId.putIfAbsent(convId, entity)
            }
        }
        if (!settings.enabled) {
            return MindProactiveSnapshot(
                unreadDispatches = emptyList(),
                focusOverview = QuietDeskFocusOverviewUi(),
                dispatchesById = byId,
                dispatchesByConversationId = byConvId,
            )
        }
        val unreadUi = unreadEntities.map { entity ->
            ProactiveDispatchUi(
                id = entity.id,
                topicKey = entity.topicKey,
                title = entity.title,
                preview = entity.preview,
                originSummary = entity.originSummary,
                briefSlug = entity.briefSlug?.takeIf { it.isNotBlank() },
                targetConversationId = resolveDispatchTargetConversationId(entity),
                createdAtMs = entity.createdAt,
            )
        }
        val activeTopics = runCatching {
            val focusSnap = MindVaultRepository.snapshot(appContext, MindVolume.FOCUS)
            val doc = MindMarkdownStructuredCodec.parse(focusSnap.content)
            doc.findSection(MindMarkdownStructuredCodec.FOCUS_SECTION_ACTIVE)
                ?.items
                ?.mapNotNull { item -> item.text.trim().takeIf { it.isNotEmpty() } }
                .orEmpty()
        }.getOrDefault(emptyList())
        val recentBriefs = runCatching {
            MindVaultRepository.listBriefs(appContext, limit = 5).map { brief ->
                MindBriefSummaryUi(
                    slug = brief.slug,
                    title = brief.title,
                    summary = brief.summary,
                    byteSize = brief.byteSize,
                    updatedAtMs = brief.updatedAtMs,
                    topicKey = brief.topicKey,
                )
            }
        }.getOrDefault(emptyList())
        return MindProactiveSnapshot(
            unreadDispatches = unreadUi,
            focusOverview = QuietDeskFocusOverviewUi(
                activeCount = activeTopics.size,
                activeItems = activeTopics.take(8),
                recentBriefs = recentBriefs,
            ),
            dispatchesById = byId,
            dispatchesByConversationId = byConvId,
        )
    }

    private fun applyMindProactiveSnapshot(snapshot: MindProactiveSnapshot) {
        mindDispatchesById = snapshot.dispatchesById
        mindDispatchesByConversationId = snapshot.dispatchesByConversationId
        latestUnreadProactiveDispatches = snapshot.unreadDispatches.filterNot {
            it.id in locallyDismissedDispatchIds
        }
        latestFocusOverview = snapshot.focusOverview
        syncActiveProactiveState()
        conversationPaneState = conversationPaneState.copy(
            proactiveDispatches = latestUnreadProactiveDispatches.take(3),
            onOpenProactiveDispatch = onOpenProactiveDispatchFromPane,
            onDismissProactiveDispatch = onDismissProactiveDispatchFromPane,
        )
    }

    private fun syncActiveProactiveState() {
        val currentId = selectedConversationId
        if (currentId == null) {
            homeState = decorateWithProactiveState(null, homeState)
            return
        }
        val currentState = conversationsById[currentId] ?: homeState
        val decorated = decorateWithProactiveState(currentId, currentState)
        if (decorated != currentState) {
            conversationsById = conversationsById + (currentId to decorated)
        }
        homeState = decorated
    }

    private fun resolveDispatchTargetConversationId(entity: MindProactiveDispatchEntity): String? =
        entity.conversationId?.takeIf { it.isNotBlank() }
            ?: entity.archiveConversationKey?.takeIf { it.isNotBlank() }?.let { key ->
                archiveConversationId(AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE, key)
            }

    private fun isProactiveMindConversation(
        conversationId: String?,
        state: AgentChatHomeUiState,
    ): Boolean {
        if (state.proactiveLead != null) return true
        if (conversationId != null && conversationId in mindDispatchesByConversationId) return true
        if (state.appliedRuntimeRunIds.any { it.startsWith("pulse-") }) return true
        return state.roleplay == null && state.journal.firstOrNull()?.role == "assistant"
    }

    private fun decorateWithProactiveState(
        conversationId: String?,
        state: AgentChatHomeUiState,
    ): AgentChatHomeUiState {
        val resolvedLead = resolveProactiveLead(conversationId, state.proactiveLead)
        val quietDesk = latestUnreadProactiveDispatches.take(2)
        val overview = latestFocusOverview
        if (state.proactiveLead == resolvedLead &&
            state.quietDeskDispatches == quietDesk &&
            state.focusOverview == overview &&
            state.proactiveCallbacks === proactiveHomeCallbacks
        ) {
            return state
        }
        return state.copy(
            proactiveLead = resolvedLead,
            quietDeskDispatches = quietDesk,
            focusOverview = overview,
            proactiveCallbacks = proactiveHomeCallbacks,
        )
    }

    private fun resolveProactiveLead(
        conversationId: String?,
        existing: ProactiveConversationLeadUi?,
    ): ProactiveConversationLeadUi? {
        val entity = existing?.dispatchId?.let(mindDispatchesById::get)
            ?: conversationId?.let(mindDispatchesByConversationId::get)
        if (entity == null && existing == null) return null
        val dispatchId = entity?.id ?: existing?.dispatchId
        val dismissed = (dispatchId != null && dispatchId in locallyDismissedDispatchIds) ||
            entity?.status == ProactiveDispatchStatus.DISMISSED.wireValue ||
            existing?.isDismissed == true
        val proposal = entity?.pendingActionJson?.let(PendingActionProposal::decodeOrNull)
        val pendingActionUi = when {
            proposal != null -> ProactivePendingActionUi(
                id = proposal.id,
                title = proposal.title,
                summary = proposal.summary,
                toolName = proposal.toolName,
                evidenceBriefSlug = proposal.evidenceBriefSlug?.takeIf { it.isNotBlank() },
                status = proposal.status,
                isBusy = dispatchId != null && dispatchId in busyPendingActionDispatchIds,
                resultMessage = dispatchId?.let(pendingActionResultMessages::get),
            )
            existing?.pendingAction != null -> existing.pendingAction.copy(
                isBusy = dispatchId != null && dispatchId in busyPendingActionDispatchIds,
                resultMessage = dispatchId?.let(pendingActionResultMessages::get)
                    ?: existing.pendingAction.resultMessage,
            )
            else -> null
        }
        return ProactiveConversationLeadUi(
            dispatchId = dispatchId,
            originSummary = entity?.originSummary?.takeIf { it.isNotBlank() }
                ?: existing?.originSummary.orEmpty(),
            briefSlug = entity?.briefSlug?.takeIf { it.isNotBlank() }
                ?: existing?.briefSlug?.takeIf { it.isNotBlank() },
            isDismissed = dismissed,
            pendingAction = pendingActionUi,
        )
    }

    private fun buildProactiveLeadFromArchivePayload(
        payload: AgentExternalArchivePayload,
        fallback: ProactiveConversationLeadUi?,
    ): ProactiveConversationLeadUi {
        val proposal = PendingActionProposal.decodeOrNull(payload.pendingActionJson)
        return ProactiveConversationLeadUi(
            dispatchId = payload.dispatchId ?: fallback?.dispatchId,
            originSummary = payload.originSummary?.takeIf { it.isNotBlank() }
                ?: fallback?.originSummary.orEmpty(),
            briefSlug = payload.briefSlug?.takeIf { it.isNotBlank() }
                ?: fallback?.briefSlug,
            isDismissed = fallback?.isDismissed == true,
            pendingAction = proposal?.let {
                ProactivePendingActionUi(
                    id = it.id,
                    title = it.title,
                    summary = it.summary,
                    toolName = it.toolName,
                    evidenceBriefSlug = it.evidenceBriefSlug?.takeIf { slug -> slug.isNotBlank() },
                    status = it.status,
                )
            } ?: fallback?.pendingAction,
        )
    }

    private suspend fun materializeOrSyncProactiveConversation(
        entity: MindProactiveDispatchEntity,
        conversationId: String,
    ) {
        withContext(Dispatchers.Main.immediate) {
            mindDispatchesById = mindDispatchesById + (entity.id to entity)
            mindDispatchesByConversationId = mindDispatchesByConversationId + (conversationId to entity)
            val existing = conversationsById[conversationId]
            if (existing == null) {
                val body = entity.preview.ifBlank { entity.title }
                val messageId = "assistant-mind-${entity.id}"
                val transcript = listOf(
                    AgentModelClient.ConversationMessage(
                        role = "assistant",
                        content = body,
                        messageId = messageId,
                    ),
                )
                val created = emptyChatState(defaultReasoningEffort()).withCurrentReasoningCapabilities().copy(
                    messages = listOf(AgentMessageUi(id = messageId, content = body)),
                    history = transcript,
                    journal = transcript,
                )
                conversationTitles = conversationTitles + (conversationId to entity.title)
                conversationUpdatedAt = conversationUpdatedAt + (conversationId to entity.createdAt)
                updateConversation(conversationId, created, updateTimestamp = false)
                refreshConversationSummaries()
                persistConversations()
            } else {
                updateConversation(conversationId, existing, updateTimestamp = false)
            }
        }
    }

    fun openProactiveDispatch(dispatchId: String) {
        if (dispatchId.isBlank()) return
        scope.launch {
            val entity = withContext(Dispatchers.IO) {
                runCatching { EtaDatabase.get(appContext).mindDao().getDispatch(dispatchId) }.getOrNull()
            } ?: withContext(Dispatchers.Main.immediate) { mindDispatchesById[dispatchId] } ?: return@launch
            val archiveKey = entity.archiveConversationKey?.takeIf { it.isNotBlank() }
            if (archiveKey != null) {
                importArchivedExternalRuns(includeMindConversationKey = archiveKey)
            }
            val conversationId = resolveDispatchTargetConversationId(entity)
                ?: archiveConversationId(AgentRuntimeWire.ETA_MIND_PULSE_HANDOFF_SOURCE, "mind_dispatch:${entity.id}")
            materializeOrSyncProactiveConversation(entity, conversationId)
            ensureConversationLoaded(conversationId)
            withContext(Dispatchers.Main.immediate) {
                selectConversation(conversationId)
            }
            withContext(Dispatchers.IO) {
                runCatching {
                    MindPulseCoordinator.markDispatchOpened(appContext, entity.id, conversationId)
                }
            }
        }
    }

    fun dismissProactiveDispatch(dispatchId: String) {
        if (dispatchId.isBlank()) return
        locallyDismissedDispatchIds = locallyDismissedDispatchIds + dispatchId
        latestUnreadProactiveDispatches = latestUnreadProactiveDispatches.filterNot { it.id == dispatchId }
        conversationPaneState = conversationPaneState.copy(
            proactiveDispatches = latestUnreadProactiveDispatches.take(3),
        )
        syncActiveProactiveState()
        scope.launch(Dispatchers.IO) {
            runCatching {
                MindPulseCoordinator.dismissDispatch(appContext, dispatchId)
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("mind_dispatch_dismiss_failed") {
                    "Mind proactive dispatch dismiss failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun muteProactiveDispatchTopic(dispatchId: String) {
        if (dispatchId.isBlank()) return
        locallyDismissedDispatchIds = locallyDismissedDispatchIds + dispatchId
        latestUnreadProactiveDispatches = latestUnreadProactiveDispatches.filterNot { it.id == dispatchId }
        conversationPaneState = conversationPaneState.copy(
            proactiveDispatches = latestUnreadProactiveDispatches.take(3),
        )
        syncActiveProactiveState()
        scope.launch(Dispatchers.IO) {
            runCatching {
                MindPulseCoordinator.muteDispatchTopic(appContext, dispatchId)
            }.onFailure { throwable ->
                AndroidAgentLogger.warnThrottled("mind_dispatch_mute_failed") {
                    "Mind proactive dispatch mute failed: type=${throwable.safeLogType()}"
                }
            }
        }
    }

    private fun approveProactivePendingAction(dispatchId: String) {
        if (dispatchId.isBlank() || dispatchId in busyPendingActionDispatchIds) return
        busyPendingActionDispatchIds = busyPendingActionDispatchIds + dispatchId
        syncActiveProactiveState()
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { MindPulseCoordinator.approvePendingAction(appContext, dispatchId) }
                    .getOrElse { Result.failure(it) }
            }
            val updatedEntity = withContext(Dispatchers.IO) {
                runCatching { EtaDatabase.get(appContext).mindDao().getDispatch(dispatchId) }.getOrNull()
            }
            withContext(Dispatchers.Main.immediate) {
                busyPendingActionDispatchIds = busyPendingActionDispatchIds - dispatchId
                if (updatedEntity != null) {
                    mindDispatchesById = mindDispatchesById + (dispatchId to updatedEntity)
                    resolveDispatchTargetConversationId(updatedEntity)?.let { convId ->
                        mindDispatchesByConversationId = mindDispatchesByConversationId + (convId to updatedEntity)
                    }
                }
                val latestStatus = updatedEntity?.pendingActionJson
                    ?.let(PendingActionProposal::decodeOrNull)
                    ?.status
                val feedback = outcome.fold(
                    onSuccess = { summary ->
                        summary.trim().ifEmpty {
                            appContext.getString(R.string.mind_proactive_pending_executed)
                        }
                    },
                    onFailure = { throwable ->
                        AndroidAgentLogger.warnThrottled("mind_pending_action_approve_failed") {
                            "Mind pending action approve failed: type=${throwable.safeLogType()}"
                        }
                        if (latestStatus == PendingActionProposal.STATUS_EXPIRED) {
                            appContext.getString(R.string.mind_proactive_pending_expired)
                        } else {
                            appContext.getString(R.string.mind_proactive_pending_failed)
                        }
                    },
                )
                pendingActionResultMessages = pendingActionResultMessages + (dispatchId to feedback)
                syncActiveProactiveState()
            }
        }
    }

    private fun rejectProactivePendingAction(dispatchId: String) {
        if (dispatchId.isBlank() || dispatchId in busyPendingActionDispatchIds) return
        busyPendingActionDispatchIds = busyPendingActionDispatchIds + dispatchId
        syncActiveProactiveState()
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { MindPulseCoordinator.rejectPendingAction(appContext, dispatchId) }
                    .onFailure { throwable ->
                        AndroidAgentLogger.warnThrottled("mind_pending_action_reject_failed") {
                            "Mind pending action reject failed: type=${throwable.safeLogType()}"
                        }
                    }
            }
            val updatedEntity = withContext(Dispatchers.IO) {
                runCatching { EtaDatabase.get(appContext).mindDao().getDispatch(dispatchId) }.getOrNull()
            }
            withContext(Dispatchers.Main.immediate) {
                busyPendingActionDispatchIds = busyPendingActionDispatchIds - dispatchId
                if (updatedEntity != null) {
                    mindDispatchesById = mindDispatchesById + (dispatchId to updatedEntity)
                    resolveDispatchTargetConversationId(updatedEntity)?.let { convId ->
                        mindDispatchesByConversationId = mindDispatchesByConversationId + (convId to updatedEntity)
                    }
                }
                syncActiveProactiveState()
            }
        }
    }

    private suspend fun loadProactiveBrief(slug: String): MindBriefReaderUi? = withContext(Dispatchers.IO) {
        runCatching {
            MindVaultRepository.readBrief(appContext, slug)?.let { doc ->
                MindBriefReaderUi(
                    slug = doc.slug,
                    title = doc.title,
                    summary = doc.summary,
                    content = doc.content,
                    updatedAtMs = doc.updatedAtMs,
                )
            }
        }.getOrNull()
    }

    private suspend fun exportProactiveBriefToWorkspace(slug: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            MindVaultRepository.exportBriefToWorkspace(appContext, slug)
            slug
        }.getOrNull()
    }

    private suspend fun awaitPendingPersistence() {
        val current = synchronized(persistenceLock) { persistenceJob }
        current?.join()
    }

    private fun conversationContentMatches(conversationId: String, query: String): Boolean {
        val state = conversationsById[conversationId] ?: return false
        val cached = contentMatchCache[conversationId]
        if (cached != null && cached.query == query && cached.state === state) {
            return cached.matches
        }
        val matches = state.contentMatches(query) { code -> noticeText(code) }
        contentMatchCache[conversationId] = ContentMatchCacheEntry(query, state, matches)
        return matches
    }

    private fun persistConversations(onSaved: (() -> Unit)? = null): Deferred<Boolean> {
        val selected = selectedConversationId
        val conversations = conversationsById
        val titles = conversationTitles
        val timestamps = conversationUpdatedAt
        val pinned = conversationPinnedIds
        val projectIds = conversationProjectIds
        return synchronized(persistenceLock) {
            // 未保存会阻止结果回执和 write-ahead 运行，由导入后的重载或失败后的补写收尾。
            if (persistencePaused) return CompletableDeferred(false)
            val previous = persistenceJob
            val persistence = conversationPersistence
            scope.async(Dispatchers.IO) {
                try {
                    previous?.join()
                    persistence.save(appContext,
                        AgentConversationStore.Snapshot(selected, conversations, titles, timestamps, pinned, projectIds))
                    applyPendingCategoryIfNeeded(selected)
                    onSaved?.invoke()
                    scope.launch(Dispatchers.Main.immediate) { releaseInactiveConversations(conversations) }
                    true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (throwable: Throwable) {
                    AndroidAgentLogger.error(
                        "Agent conversation persistence failed: type=${throwable.safeLogType()}"
                    )
                    false
                }
            }.also { persistenceJob = it }
        }
    }

    private companion object {
        const val MAX_TITLE_CHARS = 24
        const val MAX_PREVIEW_CHARS = 48
        const val LEGACY_STOPPED_ERROR = "已停止"
        const val SYNTHETIC_STATUS_STOPPED = "eta_status:stopped"

        /** 探测 ZIP 魔数（PK\x03\x04）：导入时用 PushbackInputStream 回退，不再需要预读长度。 */
        private val SHARED_IMAGE_EXTENSIONS = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif",
        )

        fun emptyChatState(thinkingEnabled: Boolean): AgentChatHomeUiState =
            emptyChatState(ReasoningEffort.fromLegacy(thinkingEnabled))

        fun emptyChatState(reasoningEffort: ReasoningEffort): AgentChatHomeUiState =
            AgentChatHomeUiState(
                messages = emptyList(),
                history = emptyList(),
                journal = emptyList(),
                input = "",
                isStreaming = false,
                thinkingEnabled = reasoningEffort.enablesReasoning,
                reasoningEffort = reasoningEffort,
            )

        fun newConversationId(): String = "conv-${UUID.randomUUID()}"
    }
}

internal data class MessageRevisionImpact(
    val laterTurnCount: Int,
)

private data class ContentMatchCacheEntry(
    val query: String,
    val state: AgentChatHomeUiState,
    val matches: Boolean,
)

private fun AgentChatHomeUiState.canReplaceMessageWindowOf(saved: AgentChatHomeUiState): Boolean =
    isConversationLoaded && !isStreaming && messageEdit == null &&
        messages === saved.messages && messageStartIndex == saved.messageStartIndex &&
        history === saved.history && journal === saved.journal && roleplayMessages == saved.roleplayMessages

private fun String.isReadOnlyExternalArchiveConversation(): Boolean =
    startsWith(AgentConversationIdentity.EXTERNAL_ARCHIVE_PREFIX)

private fun agentBooleanForUi(key: String): Boolean {
    return Prefs.isEnabled(key)
}

/** 侧栏「新建会话」绑定角色的 Prefs 键。 */
private const val CHARACTER_FOR_NEW_CHAT_KEY = "character_for_new_chat"
private const val CHARACTER_FOR_NEW_CHAT_DISABLED_KEY = "character_for_new_chat_disabled"
