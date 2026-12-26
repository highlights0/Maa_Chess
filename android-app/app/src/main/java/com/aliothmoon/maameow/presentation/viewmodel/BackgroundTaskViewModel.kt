package com.aliothmoon.maameow.presentation.viewmodel

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.Surface
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aliothmoon.maameow.R
import com.aliothmoon.maameow.RemoteService
import com.aliothmoon.maameow.data.config.MaaPathConfig
import com.aliothmoon.maameow.data.model.LogItem
import com.aliothmoon.maameow.data.model.TaskParamProvider
import com.aliothmoon.maameow.data.model.TaskTypeInfo
import com.aliothmoon.maameow.data.preferences.AppSettingsManager
import com.aliothmoon.maameow.data.preferences.TaskChainState
import com.aliothmoon.maameow.domain.launch.LaunchPipeline
import com.aliothmoon.maameow.domain.launch.LaunchPresentation
import com.aliothmoon.maameow.domain.launch.PlanSideTaskRunner
import com.aliothmoon.maameow.domain.launch.LaunchRequest
import com.aliothmoon.maameow.domain.launch.LaunchSession
import com.aliothmoon.maameow.domain.launch.LaunchUserEvent
import com.aliothmoon.maameow.domain.models.RunMode
import com.aliothmoon.maameow.domain.launch.toCountdownState
import com.aliothmoon.maameow.constant.Packages
import com.aliothmoon.maameow.domain.service.AchievementReporter
import com.aliothmoon.maameow.domain.service.AppAliveChecker
import com.aliothmoon.maameow.domain.service.GameFpsWatcher
import com.aliothmoon.maameow.domain.service.GameMuteCoordinator
import com.aliothmoon.maameow.domain.service.MaaCompositionService
import com.aliothmoon.maameow.domain.service.MaaSessionLogger
import com.aliothmoon.maameow.domain.service.ScreenPowerController
import com.aliothmoon.maameow.domain.service.TaskEndRegistry
import com.aliothmoon.maameow.domain.state.MaaExecutionState
import com.aliothmoon.maameow.domain.state.isIdle
import com.aliothmoon.maameow.domain.usecase.PrepareTaskStartUseCase
import com.aliothmoon.maameow.domain.usecase.TaskStartContext
import com.aliothmoon.maameow.domain.usecase.TaskStartDecision
import com.aliothmoon.maameow.domain.usecase.TaskStartMode
import com.aliothmoon.maameow.domain.xiangqi.XiangqiBoardCalibration
import com.aliothmoon.maameow.domain.xiangqi.XiangqiCalibrationStore
import com.aliothmoon.maameow.domain.xiangqi.XiangqiCalibrationRequired
import com.aliothmoon.maameow.domain.xiangqi.XiangqiDisplayGeometry
import com.aliothmoon.maameow.domain.xiangqi.XiangqiMove
import com.aliothmoon.maameow.domain.xiangqi.XiangqiGameSession
import com.aliothmoon.maameow.domain.xiangqi.XiangqiRules
import com.aliothmoon.maameow.domain.xiangqi.XiangqiTrace
import com.aliothmoon.maameow.domain.xiangqi.XiangqiNanoV3Recognizer
import com.aliothmoon.maameow.domain.xiangqi.XiangqiRecognitionResult
import com.aliothmoon.maameow.domain.xiangqi.screenPoint
import com.aliothmoon.maameow.domain.xiangqi.PikafishAnalyzer
import com.aliothmoon.maameow.domain.xiangqi.XiangqiDifficulty
import com.aliothmoon.maameow.manager.RemoteServiceManager
import com.aliothmoon.maameow.overlay.OverlayController
import com.aliothmoon.maameow.presentation.state.BackgroundTaskState
import com.aliothmoon.maameow.presentation.state.PreviewTouchMarker
import com.aliothmoon.maameow.presentation.state.XiangqiRecognitionUiState
import com.aliothmoon.maameow.presentation.state.requestXiangqiStop
import com.aliothmoon.maameow.presentation.state.correctAssumedXiangqiTurn
import com.aliothmoon.maameow.presentation.state.UiEffect
import com.aliothmoon.maameow.remote.AppAliveStatus
import com.aliothmoon.maameow.presentation.view.panel.PanelDialogConfirmAction
import com.aliothmoon.maameow.presentation.view.panel.PanelDialogUiState
import com.aliothmoon.maameow.presentation.view.panel.PanelTab
import com.aliothmoon.maameow.schedule.model.CountdownState
import com.aliothmoon.maameow.service.AccessibilityHelperService
import com.aliothmoon.maameow.utils.Misc
import com.aliothmoon.maameow.utils.i18n.UiText
import com.aliothmoon.maameow.utils.i18n.LocalizedException
import com.aliothmoon.maameow.utils.i18n.uiTextOf
import com.aliothmoon.maameow.utils.i18n.resolve
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.aliothmoon.maameow.domain.service.XiangqiAutomationService
import com.aliothmoon.maameow.domain.xiangqi.XiangqiBoardImage
import com.aliothmoon.maameow.domain.xiangqi.XiangqiSquare
import com.aliothmoon.maameow.domain.xiangqi.confirmEmptySquareFromObservedMove
import com.aliothmoon.maameow.domain.xiangqi.resolveXiangqiTurn
import com.aliothmoon.maameow.domain.xiangqi.isObservedNewOpening
import com.aliothmoon.maameow.domain.xiangqi.XiangqiFrameNotReady
import com.aliothmoon.maameow.domain.xiangqi.XiangqiMoveNotApplied
import com.aliothmoon.maameow.domain.xiangqi.awaitXiangqiMoveConfirmation
import com.aliothmoon.maameow.domain.xiangqi.runXiangqiAutomaticTurn
import com.aliothmoon.maameow.domain.xiangqi.canRescanXiangqiBeforeInput
import com.aliothmoon.maameow.domain.xiangqi.XiangqiTurnCue
import com.aliothmoon.maameow.domain.xiangqi.XiangqiTurnCueDetector
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

class BackgroundTaskViewModel(
    val chainState: TaskChainState,
    private val prepareTaskStart: PrepareTaskStartUseCase,
    private val compositionService: MaaCompositionService,
    private val sessionLogger: MaaSessionLogger,
    private val appSettingsManager: AppSettingsManager,
    private val pathConfig: MaaPathConfig,
    private val achievementReporter: AchievementReporter,
    private val gameMuteCoordinator: GameMuteCoordinator,
    gameFpsWatcher: GameFpsWatcher,
    private val launchPipeline: LaunchPipeline,
    private val taskEndRegistry: TaskEndRegistry,
    private val application: Context,
    private val sideTaskRunner: PlanSideTaskRunner,
    private val screenPower: ScreenPowerController,
    private val appAliveChecker: AppAliveChecker,
    private val xiangqiRecognizer: XiangqiNanoV3Recognizer,
    private val overlayController: OverlayController,
    private val pikafishAnalyzer: PikafishAnalyzer,
) : ViewModel() {

    private companion object {
        const val GAME_ON_DISPLAY_POLL_MS = 2_000L
    }

    val launchSession: StateFlow<LaunchSession> = launchPipeline.session
    val countdownState: StateFlow<CountdownState> = launchPipeline.session
        .map { it.toCountdownState() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, CountdownState.Idle)

    /**
     * 导航用：仅后台 Dialog 倒计时时置位
     * 前台无倒计时不导航，避免强行拉回主 Tab
     */
    val pendingNavigateRequestId: StateFlow<String?> = launchPipeline.session
        .map { session ->
            when (session) {
                is LaunchSession.InFlight -> {
                    if (session.presentation != LaunchPresentation.DIALOG) null
                    else when (session.phase) {
                        is LaunchSession.Phase.Counting,
                        LaunchSession.Phase.Preparing,
                        LaunchSession.Phase.Starting -> session.request.requestId

                        else -> null
                    }
                }

                LaunchSession.Idle -> null
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _state = MutableStateFlow(BackgroundTaskState())
    val state: StateFlow<BackgroundTaskState> = _state.asStateFlow()
    val logs: StateFlow<List<LogItem>> = sessionLogger.logs

    private val previewSurface = PreviewSurfaceHandover()
    val previewSurfaceEpoch: StateFlow<Int> = previewSurface.surfaceEpoch

    val isGameMuted: StateFlow<Boolean> = gameMuteCoordinator.isMuted

    // 后台模式游戏实时帧率，null = 未监控
    val gameFps: StateFlow<Float?> = gameFpsWatcher.fps

    @OptIn(ExperimentalCoroutinesApi::class)
    val gameOnDisplay: StateFlow<Boolean> = combine(
        compositionService.backgroundDisplayPackage,
        compositionService.state,
    ) { pkg, maa -> pkg.takeIf { maa == MaaExecutionState.IDLE || maa == MaaExecutionState.ERROR } }
        .distinctUntilChanged()
        .flatMapLatest { pkg ->
            if (pkg == null) {
                flowOf(false)
            } else {
                flow {
                    while (true) {
                        emit(appAliveChecker.isAppOnBackgroundDisplay(pkg) == true)
                        delay(GAME_ON_DISPLAY_POLL_MS)
                    }
                }
            }
        }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val selectedGameClientType = MutableStateFlow<String?>(null)
    private val _gameStatus = MutableStateFlow(AppAliveStatus.UNKNOWN)
    val gameStatus: StateFlow<Int> = _gameStatus.asStateFlow()
    private val _gameSwitchBusy = MutableStateFlow(false)
    val gameSwitchBusy: StateFlow<Boolean> = _gameSwitchBusy.asStateFlow()

    // 调试截图结果（已本地化的提示文案），供 UI 以 Toast 展示
    private val _screenshotMessage = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val screenshotMessage: SharedFlow<String> = _screenshotMessage.asSharedFlow()

    private val _xiangqiRecognition = MutableStateFlow(XiangqiRecognitionUiState())
    val xiangqiRecognition: StateFlow<XiangqiRecognitionUiState> = _xiangqiRecognition.asStateFlow()
    val xiangqiEngineSupported: Boolean get() = pikafishAnalyzer.isSupported
    val xiangqiModelStatus = xiangqiRecognizer.modelStatus

    private val _effects = Channel<UiEffect>(Channel.BUFFERED)
    val effects: Flow<UiEffect> = _effects.receiveAsFlow()

    private val touchPreviewController = TouchPreviewController(viewModelScope)
    val markers: StateFlow<List<PreviewTouchMarker>> = touchPreviewController.markers
    private var pendingStart: PendingStart? = null

    private data class PendingStart(
        val context: TaskStartContext,
    )

    init {
        Timber.i("BackgroundTaskViewModel inited")
        observeServiceState()
        observeTaskEnd()
        observeTouchPreviewToggle()
        observeDefaultTaskSelection()
        observeGameStatus()
        viewModelScope.launch { xiangqiRecognizer.refreshModelStatus() }
        viewModelScope.launch {
            appSettingsManager.xiangqiDifficulty.collect { difficulty ->
                // Also invalidate overlay routes after a settings restore.
                _xiangqiRecognition.update { it.invalidateStaleAnalysis(difficulty) }
            }
        }
    }

    private fun observeGameStatus() {
        viewModelScope.launch {
            merge(
                compositionService.state.map { },
                compositionService.backgroundDisplayPackage.map { },
                RemoteServiceManager.state.map { },
                taskEndRegistry.taskEnded.map { },
            ).collectLatest { updateGameStatus() }
        }
    }

    fun refreshGameStatus(clientType: String? = null) {
        if (clientType != null) selectedGameClientType.value = clientType
        viewModelScope.launch { updateGameStatus() }
    }

    // 启停进行中不刷新，免得拉起前的旧状态盖掉结果
    private suspend fun updateGameStatus() {
        val status = currentGamePackage()?.let { appAliveChecker.isAppAlive(it) } ?: AppAliveStatus.UNKNOWN
        if (!_gameSwitchBusy.value) _gameStatus.value = status
    }

    private fun currentGamePackage(): String? {
        val clientType = selectedGameClientType.value
            ?: if (compositionService.state.value.isIdle) {
                chainState.clientType
            } else {
                chainState.lastUsedClientType ?: chainState.clientType
            }
        return compositionService.backgroundDisplayPackage.value ?: Packages[clientType]
    }

    /**
     * 前台模式通过 Android 启动器拉起游戏，不要求 Shizuku / Root。
     * 后台模式复用远端虚拟显示启动链；已运行的游戏会被移入目标显示器。
     */
    fun startGame(clientType: String? = null) {
        val targetClientType = clientType ?: chainState.clientType
        selectedGameClientType.value = targetClientType
        val pkg = Packages[targetClientType] ?: return
        if (!compositionService.state.value.isIdle || !_gameSwitchBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            var running = false
            try {
                if (targetClientType == "Xiangqi" && appSettingsManager.runMode.value == RunMode.FOREGROUND &&
                    !Settings.canDrawOverlays(application)) {
                    _effects.send(UiEffect.toast(R.string.xiangqi_foreground_overlay_required))
                    return@launch
                }
                running = if (appSettingsManager.runMode.value == RunMode.FOREGROUND) {
                    val intent = application.packageManager.getLaunchIntentForPackage(pkg)
                    if (intent == null) {
                        false
                    } else {
                        runCatching {
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            application.startActivity(intent)
                            true
                        }.onFailure { Timber.e(it, "Failed to launch game: %s", pkg) }
                            .getOrDefault(false)
                    }
                } else {
                    compositionService.launchGame(targetClientType)
                }
                if (running) {
                    _gameStatus.value = AppAliveStatus.ALIVE
                    if (targetClientType == "Xiangqi" && appSettingsManager.runMode.value == RunMode.FOREGROUND) {
                        try {
                            overlayController.show(appSettingsManager.overlayControlMode.value)
                            overlayController.hideFloatBall()
                            overlayController.showMainPanel()
                            XiangqiTrace("game-launch").event("panel.requested", "mode=FOREGROUND")
                        } catch (error: Exception) {
                            Timber.e(error, "show Xiangqi panel after game launch failed")
                            _effects.send(UiEffect.toast(R.string.home_toast_start_overlay_failed, error.message.orEmpty()))
                        }
                    }
                }
                else _effects.send(UiEffect.toast(R.string.bg_action_start_game_failed))
            } finally {
                _gameSwitchBusy.value = false
            }
            if (!running) updateGameStatus()
        }
    }

    fun closeGame(clientType: String? = null) {
        if (clientType != null) selectedGameClientType.value = clientType
        val pkg = currentGamePackage() ?: return
        if (!_gameSwitchBusy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                if (!compositionService.closeGame(pkg)) {
                    _effects.send(UiEffect.toast(R.string.bg_action_close_game_failed))
                }
            } finally {
                _gameSwitchBusy.value = false
            }
            updateGameStatus()
        }
    }

    /**
     * 首次进入 / 选中失效时默认打开任务链第一项，避免右侧一直停在空占位。
     * 新增任务、配置管理模式下不自动改写选中。
     */
    private fun observeDefaultTaskSelection() {
        viewModelScope.launch {
            combine(chainState.chain, _state) { nodes, ui ->
                resolveTaskPanelSelectedNodeId(
                    nodes = nodes,
                    selectedNodeId = ui.selectedNodeId,
                    isAddingTask = ui.isAddingTask,
                    isProfileMode = ui.isProfileMode,
                )
            }
                .distinctUntilChanged()
                .collect { resolved ->
                    if (_state.value.selectedNodeId != resolved) {
                        _state.update { it.copy(selectedNodeId = resolved) }
                    }
                }
        }
    }

    private fun observeTouchPreviewToggle() {
        viewModelScope.launch {
            appSettingsManager.showTouchPreview.collect { enabled ->
                touchPreviewController.onTouchCallbackChange(enabled)
            }
        }
    }

    private fun observeServiceState() {
        viewModelScope.launch {
            RemoteServiceManager.state
                .drop(1)
                .collect { state ->
                    when (state) {
                        // 服务重连
                        is RemoteServiceManager.ServiceState.Connected -> {
                            onServiceReconnected(state.service)
                        }

                        is RemoteServiceManager.ServiceState.Error -> {
                            touchPreviewController.onClear()
                        }

                        else -> Unit
                    }
                }
        }
    }

    fun onServiceReconnected(srv: RemoteService) {
        previewSurface.onServiceConnected(srv)
        val enabled = appSettingsManager.showTouchPreview.value
        touchPreviewController.onTouchCallbackChange(enabled)
    }

    private fun observeTaskEnd() {
        viewModelScope.launch {
            taskEndRegistry.taskEnded.collect { reason ->
                // 关游戏由 TaskEndRegistry 做，这里只提示
                if (reason != TaskEndRegistry.Reason.MANUAL
                    && appSettingsManager.closeAppOnTaskEnd.value
                ) {
                    _effects.send(UiEffect.toast(R.string.bg_toast_auto_closed_on_end))
                }
            }
        }
    }


    // ==================== Scheduled Launch ====================

    fun onExternalLaunch(request: LaunchRequest) {
        launchPipeline.execute(request)
    }

    fun onScheduledCountdownCancel() {
        launchPipeline.submit(LaunchUserEvent.Cancel)
    }

    fun onScheduledStartNow() {
        launchPipeline.submit(LaunchUserEvent.StartNow)
    }

    fun onNavigateForScheduledLaunch() {
        _state.update {
            it.copy(
                current = PanelTab.TASKS,
                selectedNodeId = null,
                isAddingTask = false,
                isEditMode = false,
                isProfileMode = false,
            )
        }
    }

    // ==================== Surface ====================

    fun onSurfaceAvailable(surface: Surface) {
        previewSurface.attach(surface, RemoteServiceManager.getInstanceOrNull())
    }

    fun onSurfaceDestroyed() {
        previewSurface.detach(RemoteServiceManager.getInstanceOrNull())?.release()
    }

    // ==================== Touch Input ====================

    fun onTouchDown(x: Int, y: Int, contact: Int) {
        val state = _xiangqiRecognition.value
        if (state.isAutoPlaying && !state.isAutoHinting) onStopAutoXiangqi("preview-touch")
        runCatching {
            RemoteServiceManager.getInstanceOrNull()?.touchDown(x, y, contact)
        }.onFailure {
            Timber.e(it, "touchDown failed at ($x, $y) contact=$contact")
        }
    }

    fun onTouchMove(x: Int, y: Int, contact: Int) {
        runCatching {
            RemoteServiceManager.getInstanceOrNull()?.touchMove(x, y, contact)
        }.onFailure {
            Timber.e(it, "touchMove failed at ($x, $y) contact=$contact")
        }
    }

    fun onTouchUp(x: Int, y: Int, contact: Int) {
        runCatching {
            RemoteServiceManager.getInstanceOrNull()?.touchUp(x, y, contact)
        }.onFailure {
            Timber.e(it, "touchUp failed at ($x, $y) contact=$contact")
        }
    }

    fun onTouchCancel() {
        runCatching {
            RemoteServiceManager.getInstanceOrNull()?.touchCancel()
        }.onFailure {
            Timber.e(it, "touchCancel failed")
        }
    }

    fun onScreenOff() {
        // 开关开启时 MainActivity 常亮，系统不会休眠；同步 binder，首次还要加载 DisplayControl，不放主线程
        viewModelScope.launch(Dispatchers.IO) {
            screenPower.powerOff(ScreenPowerController.Origin.MANUAL)
        }
    }

    // ==================== Task Chain ====================

    fun onNodeEnabledChange(nodeId: String, enabled: Boolean) {
        viewModelScope.launch {
            runCatching { chainState.setNodeEnabled(nodeId, enabled) }
                .onFailure { e ->
                    Timber.e(e, "Failed to update node enabled: ${e.message}")
                }
        }
    }

    fun onNodeMove(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            runCatching { chainState.reorderNodes(fromIndex, toIndex) }
                .onFailure { e ->
                    Timber.e(e, "Failed to reorder nodes: ${e.message}")
                }
        }
    }

    fun onNodeSelected(nodeId: String) {
        _state.update { it.copy(selectedNodeId = nodeId, isAddingTask = false) }
    }

    fun onToggleEditMode() {
        _state.update {
            it.copy(
                isEditMode = !it.isEditMode,
                isAddingTask = false,
                isProfileMode = false
            )
        }
        Timber.d("Edit mode toggled: %s", _state.value.isEditMode)
    }

    fun onToggleProfileMode() {
        _state.update {
            it.copy(
                isProfileMode = !it.isProfileMode,
                isEditMode = false,
                isAddingTask = false
            )
        }
        Timber.d("Profile mode toggled: %s", _state.value.isProfileMode)
    }

    fun onSwitchProfile(profileId: String) {
        viewModelScope.launch {
            chainState.switchProfile(profileId)
            _state.update { it.copy(selectedNodeId = null) }
        }
    }

    fun onCreateProfile() {
        viewModelScope.launch {
            chainState.createProfile()
            _state.update { it.copy(selectedNodeId = null) }
        }
    }

    fun onDeleteProfile(profileId: String) {
        viewModelScope.launch {
            chainState.removeProfile(profileId)
            _state.update { it.copy(selectedNodeId = null) }
        }
    }

    fun onRenameProfile(profileId: String, name: String) {
        viewModelScope.launch {
            chainState.renameProfile(profileId, name)
        }
    }

    fun onDuplicateProfile(profileId: String) {
        viewModelScope.launch {
            chainState.duplicateProfile(profileId)
        }
    }

    fun onReorderProfile(fromIndex: Int, toIndex: Int) {
        viewModelScope.launch {
            runCatching { chainState.reorderProfiles(fromIndex, toIndex) }
                .onFailure { e -> Timber.e(e, "Failed to reorder profile: ${e.message}") }
        }
    }

    fun onToggleAddingTask() {
        _state.update { it.copy(isAddingTask = !it.isAddingTask, selectedNodeId = null) }
        Timber.d("Adding task mode toggled: %s", _state.value.isAddingTask)
    }

    fun onAddNode(typeInfo: TaskTypeInfo) {
        viewModelScope.launch {
            val nodeId = chainState.addNode(typeInfo)
            _state.update { it.copy(isAddingTask = false, selectedNodeId = nodeId) }
        }
    }

    fun onRemoveNode(nodeId: String) {
        viewModelScope.launch {
            chainState.removeNode(nodeId)
            if (_state.value.selectedNodeId == nodeId) {
                _state.update { it.copy(selectedNodeId = null) }
            }
        }
    }

    fun onDuplicateNode(nodeId: String) {
        viewModelScope.launch {
            val newId = chainState.duplicateNode(nodeId)
            if (newId.isNotEmpty()) {
                _state.update { it.copy(selectedNodeId = newId) }
            }
        }
    }

    fun onRenameNode(nodeId: String, newName: String) {
        viewModelScope.launch {
            chainState.renameNode(nodeId, newName)
        }
    }

    fun onNodeConfigChange(nodeId: String, config: TaskParamProvider) {
        viewModelScope.launch {
            chainState.updateNodeConfig(nodeId, config)
        }
    }

    // ==================== UI State ====================

    fun onToggleFullscreenMonitor() {
        _state.update { it.copy(isFullscreenMonitor = !it.isFullscreenMonitor) }
    }

    /** 进入画中画时调用：全屏预览锁了横屏并收了系统栏，留着会干扰小窗 */
    fun onExitFullscreenMonitor() {
        if (!_state.value.isFullscreenMonitor) return
        _state.update { it.copy(isFullscreenMonitor = false) }
    }

    fun onTabChange(tab: PanelTab) {
        _state.update { it.copy(current = tab) }
    }

    // ==================== Task Execution ====================

    fun onStartTasks() {
        launchManualStart(TaskStartContext(mode = TaskStartMode.MANUAL))
    }

    fun onStartTasksFrom(nodeId: String) {
        launchManualStart(TaskStartContext(mode = TaskStartMode.MANUAL, fromNodeId = nodeId))
    }

    private fun launchManualStart(context: TaskStartContext) {
        viewModelScope.launch {
            val message = startTasksInternal(context = context)
            if (message != null && state.value.dialog == null) {
                showStartFailedDialog(message)
            }
        }
    }

    /** 手动启动（定时走 [LaunchPipeline] + [StartTaskChainUseCase]）。 */
    private suspend fun startTasksInternal(
        context: TaskStartContext,
    ): UiText? {
        val plan = when (
            val decision = prepareTaskStart(
                chain = chainState.chain.value,
                context = context,
            )
        ) {
            is TaskStartDecision.Ready -> {
                pendingStart = null
                decision.plan
            }

            is TaskStartDecision.Blocked -> {
                pendingStart = null
                val message = decision.message
                Timber.w("Validation failed: %s", message.resolve(application))
                showDialog(application.createStartBlockedDialog(message))
                return message
            }

            is TaskStartDecision.RequiresConfirmation -> {
                pendingStart = PendingStart(context.acknowledged(decision.acknowledgement))
                val message = decision.message
                showDialog(application.createStartWarningDialog(decision.acknowledgement, message))
                return message
            }
        }

        if (plan.params.isEmpty()) {
            // 只有旁路任务，不起 Core；界面上没运行态，靠 Toast 报开始与结果
            // 旁路任务跑完才返回，先切页才能边跑边看日志
            onTabChange(PanelTab.LOG)
            sideTaskRunner.runWithoutCore(plan.sideTasks) { _effects.send(UiEffect.toast(it)) }
            return null
        }

        // 必须先于静音，换进程会让旧进程收尾时解除静音
        compositionService.prepareResources(plan.clientType)

        // 先静音后拉起游戏：appops 状态持久，提前设置零成本，消除游戏启动初期的漏音空窗
        val muteRequested = appSettingsManager.muteOnGameLaunch.value
        if (muteRequested && !gameMuteCoordinator.mute(plan.clientType)) {
            _effects.send(UiEffect.toast(R.string.bg_toast_mute_failed))
        }

        val result = compositionService.start(
            tasks = plan.params,
            clientType = plan.clientType,
            preflightLogs = plan.logs,
            fallbacks = plan.fallbacks,
        )
        if (result is MaaCompositionService.StartResult.Success) {
            // 晚于 startSession 发出，拉取日志才有会话接住
            sideTaskRunner.launch(plan.sideTasks)
            achievementReporter.reportTaskStarted(
                taskCount = plan.params.size,
                launchesGame = plan.launchesGame,
                gameAliveBeforeStart = plan.gameAliveBeforeStart,
            )
        }

        val message = application.resolveTaskStartFailureMessage(result)
        if (message != null) {
            Timber.w("Start failed: %s", message.resolve(application))
            return message
        }
        onTabChange(PanelTab.LOG)
        return null
    }

    fun onStopTasks() {
        achievementReporter.reportTaskStopped()
        viewModelScope.launch {
            compositionService.stop()
        }
    }

    fun onClearLogs() {
        sessionLogger.clearRuntimeLogs()
    }

    fun onToggleGameSound() {
        viewModelScope.launch {
            val ok = gameMuteCoordinator.toggle(chainState.clientType)
            if (!ok) {
                _effects.send(UiEffect.toast(R.string.bg_toast_mute_failed))
            }
        }
    }

    /**
     * 请求远端进程抓取当前帧缓冲并保存 PNG 到 {coreRootDir}/debug/screenshots，
     * 结果通过 [screenshotMessage] 反馈给 UI。
     *
     * 由远端（shell 进程）直接落盘——它对 userDir/debug 有写权限（同 logcat 抓取），
     * 避免跨进程读取 ashmem 被 SELinux 拒绝。
     */
    fun onCaptureScreenshot() {
        viewModelScope.launch(Dispatchers.IO) {
            val savedName = runCatching {
                RemoteServiceManager.getInstanceOrNull()
                    ?.captureFramePng(pathConfig.coreDebugScreenshotsDir)
                    ?.let { File(it).name }
            }.onFailure { Timber.e(it, "captureScreenshot failed") }
                .getOrNull()
            val message = savedName
                ?.let { application.getString(R.string.bg_toast_screenshot_saved, it) }
                ?: application.getString(R.string.bg_toast_screenshot_failed)
            _screenshotMessage.tryEmit(message)
        }
    }

    private fun showStartFailedDialog(message: UiText) {
        showDialog(application.createStartFailedDialog(message))
    }

    fun onDownloadXiangqiModel() {
        viewModelScope.launch {
            _xiangqiRecognition.update { it.copy(error = null) }
            try {
                xiangqiRecognizer.downloadModel()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.e(error, "download Xiangqi recognition model failed")
                _xiangqiRecognition.update {
                    it.copy(error = application.getString(R.string.xiangqi_recognition_error_generic))
                }
            }
        }
    }


    private var xiangqiJob: Job? = null
    private var xiangqiHintWatchJob: Job? = null
    private var xiangqiStopSource: String? = null
    private val xiangqiCalibrations by lazy { XiangqiCalibrationStore(application) }

    private fun launchXiangqiOperation(name: String, automatic: Boolean = false, hintsOnly: Boolean = false, action: suspend (XiangqiTrace) -> Unit) {
        val trace = XiangqiTrace(name)
        if (xiangqiJob?.isCompleted == false || _xiangqiRecognition.value.isSavingDifficulty) {
            trace.event("blocked", "reason=busy")
            return
        }
        xiangqiHintWatchJob?.cancel()
        xiangqiStopSource = null
        _xiangqiRecognition.update { it.copy(isAutoPlaying = automatic, isAutoHinting = hintsOnly, isStoppingAutomation = false, error = null, moveError = null,
            analysisError = null, moveVerified = false, automationStatus = null) }
        xiangqiJob = viewModelScope.launch {
            var serviceRun: XiangqiAutomationService.Companion.Run? = null
            var termination = "completed"
            try {
                if (automatic) serviceRun = XiangqiAutomationService.start(application, ::onStopAutoXiangqi, hintsOnly)
                action(trace)
            } catch (error: CancellationException) {
                termination = "cancelled"
                trace.event("cancelled", "source=${xiangqiStopSource ?: "coroutine-cancelled"} message=${error.message} inputUnverified=${_xiangqiRecognition.value.inputUnverified}")
                throw error
            } catch (error: LinkageError) {
                termination = "runtime-error"
                trace.failure("runtime", error)
                _xiangqiRecognition.update { it.copy(error = application.getString(R.string.xiangqi_recognition_error_generic)) }
            } catch (error: Exception) {
                termination = "error:${error.javaClass.simpleName}"
                trace.failure("stopped", error)
                _xiangqiRecognition.update { it.copy(moveError = if (error is XiangqiCalibrationRequired) application.getString(
                    R.string.xiangqi_calibration_required, error.width, error.height)
                    else if (error is LocalizedException) error.uiText.resolve(application) else application.getString(
                    when {
                        error is XiangqiMoveNotApplied -> R.string.xiangqi_move_not_applied
                        it.inputUnverified -> R.string.xiangqi_move_unverified
                        else -> R.string.xiangqi_automation_paused
                    })) }
            } finally {
                serviceRun?.let(XiangqiAutomationService::finish)
                _xiangqiRecognition.update { it.copy(isRecognizing = false, isAnalyzing = false,
                    isExecutingMove = false, isAutoPlaying = false, isAutoHinting = false, isStoppingAutomation = false) }
                trace.event("finished", "termination=$termination source=${xiangqiStopSource} stopping=false inputUnverified=${_xiangqiRecognition.value.inputUnverified}")
                startXiangqiHintWatcher()
            }
        }
    }

    fun onRecognizeXiangqiBoard() = launchXiangqiOperation("recognize") { trace ->
        withXiangqiGame { mode, pkg ->
            _xiangqiRecognition.update { it.copy(isRecognizing = true) }
            val result = captureAndRecognizeXiangqi(mode, pkg, trace)
            acceptXiangqiObservation(result, trace)
            if (result.isComplete) _xiangqiRecognition.update { it.copy(inputUnverified = false) }
        }
    }

    fun onCalibrateXiangqiBoard() = launchXiangqiOperation("calibrate") { trace ->
        if (!Settings.canDrawOverlays(application)) {
            _effects.send(UiEffect.toast(R.string.xiangqi_foreground_overlay_required))
            return@launchXiangqiOperation
        }
        _xiangqiRecognition.update { it.copy(analysis = null) }
        val (mode, bitmap) = withXiangqiGame { mode, pkg -> mode to captureXiangqiBitmap(mode, pkg) }
        val initial = runCatching { resolveXiangqiCalibration(bitmap, mode, trace) }.getOrNull()
        trace.event("calibration.capture", "mode=$mode frame=${bitmap.width}x${bitmap.height} locatedOrManual=${initial != null}")
        overlayController.showXiangqiCalibration(bitmap, initial) { confirmed ->
            runCatching {
                check(appSettingsManager.runMode.value == mode) { "Run mode changed during calibration" }
                xiangqiCalibrations.save(mode, confirmed)
                trace.event("calibration.saved", "mode=$mode calibration=$confirmed inputSent=false")
                _xiangqiRecognition.update { it.copy(result = null, session = null, detectedSide = null, analysis = null,
                    boardChanged = true, error = null, moveError = null,
                    automationStatus = application.getString(R.string.xiangqi_calibration_saved)) }
            }.onFailure { error ->
                trace.failure("calibration.save", error)
                _xiangqiRecognition.update { it.copy(moveError = application.getString(R.string.xiangqi_calibration_save_failed)) }
            }
        }
    }

    private suspend fun <T> withXiangqiGame(action: suspend (RunMode, String?) -> T): T {
        val mode = appSettingsManager.runMode.value
        return if (mode == RunMode.FOREGROUND) withForegroundXiangqiGame { action(mode, it) }
        else action(mode, null)
    }

    private suspend fun <T> withForegroundXiangqiGame(action: suspend (String) -> T): T {
        val pkg = Packages["Xiangqi"] ?: error("Xiangqi package missing")
        val floating = overlayController.isActive.value
        overlayController.setXiangqiCaptureActive(true)
        return try {
            if (floating) {
                overlayController.hideFloatBall()
                overlayController.awaitPanelCleared()
            }
            if (!AccessibilityHelperService.isGameInForeground(pkg)) {
                val intent = application.packageManager.getLaunchIntentForPackage(pkg)
                    ?: error("Xiangqi app is not installed")
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                AccessibilityHelperService.expectGameWindow()
                application.startActivity(intent)
            }
            action(pkg)
        } finally {
            overlayController.setXiangqiCaptureActive(false)
            runCatching {
                if (floating || overlayController.isActive.value) {
                    overlayController.hideFloatBall()
                    overlayController.showMainPanel()
                } else Misc.bringAppToFront(application)
            }.onFailure { Timber.e(it, "return from Xiangqi game failed") }
        }
    }

    private suspend fun captureBackgroundXiangqiFrame(): ByteArray {
        val jpeg = withContext(Dispatchers.IO) {
            RemoteServiceManager.useRemoteService(timeoutMs = 8_000L) { service ->
                RemoteServiceManager.callOrRestart(
                    service = service, call = "captureFrameJpeg", timeoutMs = 5_000L,
                    onAbandoned = { Timber.e(it, "capture Xiangqi frame was abandoned") },
                ) { remote -> remote.captureFrameJpeg(92) }
            }
        }
        return jpeg?.takeIf { it.isNotEmpty() }
            ?: error(application.getString(R.string.xiangqi_recognition_no_frame))
    }

    private suspend fun captureXiangqiBitmap(mode: RunMode, pkg: String?): Bitmap {
        check(mode == appSettingsManager.runMode.value) { "Run mode changed" }
        return if (mode == RunMode.FOREGROUND) {
            overlayController.withXiangqiStatusCleared(_xiangqiRecognition.value.result?.calibration ?: XiangqiBoardCalibration.PHONE_1080X2400) {
                AccessibilityHelperService.captureGameBitmap(pkg ?: error("Xiangqi package missing"))
            }
        } else {
            if (!gameOnDisplay.value) throw LocalizedException(uiTextOf(R.string.xiangqi_background_game_left_display))
            withContext(Dispatchers.Default) {
                val jpeg = captureBackgroundXiangqiFrame()
                BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
                    ?: error("Cannot decode game frame")
            }
        }
    }

    private suspend fun captureStableXiangqiBitmap(mode: RunMode, pkg: String?, trace: XiangqiTrace): Bitmap {
        var previous: XiangqiBoardImage? = null
        repeat(8) { sample ->
            val bitmap = captureXiangqiBitmap(mode, pkg)
            var retained = false
            try {
                val image = withContext(Dispatchers.Default) { sampleXiangqiBitmap(bitmap, mode, trace) }
                val stable = previous?.matches(image) == true
                trace.event("capture.stability", "sample=$sample stable=$stable")
                if (stable) {
                    retained = true
                    return bitmap
                }
                previous = image
            } catch (error: XiangqiCalibrationRequired) {
                saveXiangqiUnlocatedFrame(bitmap, trace)
                throw error
            } finally { if (!retained) bitmap.recycle() }
            delay(120)
        }
        throw XiangqiFrameNotReady("Board animation did not settle")
    }

    private fun sampleXiangqiBitmap(bitmap: Bitmap, mode: RunMode, trace: XiangqiTrace): XiangqiBoardImage {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return XiangqiBoardImage.sample(pixels, bitmap.width, bitmap.height,
            xiangqiCalibrations.resolve(mode, bitmap.width, bitmap.height, pixels, trace))
    }

    private suspend fun resolveXiangqiCalibration(bitmap: Bitmap, mode: RunMode, trace: XiangqiTrace): XiangqiBoardCalibration =
        withContext(Dispatchers.Default) {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            xiangqiCalibrations.resolve(mode, bitmap.width, bitmap.height, pixels, trace)
        }

    private suspend fun saveXiangqiUnlocatedFrame(bitmap: Bitmap, trace: XiangqiTrace) {
        val recent = withContext(Dispatchers.IO) {
            val file = File(application.filesDir, "diagnostics/xiangqi-grid-unresolved.jpg")
            file.isFile && System.currentTimeMillis() - file.lastModified() in 0..10_000
        }
        if (recent) return
        saveXiangqiBoardDiagnostic(bitmap, XiangqiBoardCalibration(0.0, 0.0,
            bitmap.width - 1.0, bitmap.height - 1.0, bitmap.width, bitmap.height), "xiangqi-grid-unresolved.jpg", trace)
    }

    private suspend fun captureAndRecognizeXiangqi(mode: RunMode, pkg: String?, trace: XiangqiTrace, stable: Boolean = false): XiangqiRecognitionResult {
        trace.event("capture.request", "mode=$mode")
        val bitmap = if (stable) captureStableXiangqiBitmap(mode, pkg, trace) else captureXiangqiBitmap(mode, pkg)
        trace.event("capture.received", "frame=${bitmap.width}x${bitmap.height}")
        _xiangqiRecognition.update { it.copy(automationStatus =
            if (it.isExecutingMove) application.getString(R.string.xiangqi_auto_verifying) else null) }
        try {
            val calibration = try { resolveXiangqiCalibration(bitmap, mode, trace) }
                catch (error: XiangqiCalibrationRequired) { saveXiangqiUnlocatedFrame(bitmap, trace); throw error }
            val raw = xiangqiRecognizer.recognizeBitmap(bitmap, calibration, trace = trace)
            val known = _xiangqiRecognition.value
            val result = confirmEmptySquareFromObservedMove(raw, known.session, known.result)
            result.imageConfirmedEmpty?.let { square ->
                val probability = result.predictions.firstOrNull { it.row == square.row && it.col == square.col }?.confidence
                trace.event("recognition.image-confirmed-empty", "square=$square modelConfidence=$probability evidence=previous-observed-empty+unchanged-cell-pixels+legal-observed-transition")
            }
            result.markerConfirmedEmpty?.let { square ->
                val probability = result.predictions.firstOrNull { it.row == square.row && it.col == square.col }?.confidence
                trace.event("recognition.marker-confirmed-empty", "square=$square modelConfidence=$probability lastMove=${result.turnCue?.lastMove?.iccs} evidence=marker+legal-observed-transition")
            }
            val uncertain = result.predictions.filter { XiangqiSquare(it.row, it.col) in result.uncertainSquares }
                .joinToString { "${'a' + it.col}${9 - it.row}:${it.symbol}=${it.confidence}" }
            trace.event("recognition", "complete=${result.isComplete} rawComplete=${raw.isComplete} uncertain=${result.uncertainSquares.size} details=$uncertain confidence=${result.meanConfidence} problem=${result.problemCode} board=${result.fenBoard}")
            if (!result.isComplete) {
                val name = if (result.problemCode == XiangqiNanoV3Recognizer.PROBLEM_GENERAL_COUNT) "xiangqi-failed-generals.jpg" else "xiangqi-failed-squares.jpg"
                saveXiangqiBoardDiagnostic(bitmap, result.calibration, name, trace)
            }
            if (result.isComplete && known.session == null) {
                saveXiangqiBoardDiagnostic(bitmap, result.calibration, "xiangqi-initial-board.jpg", trace)
            } else if (result.isComplete && result.turnCue == null && known.defaultRedTurn) {
                saveXiangqiBoardDiagnostic(bitmap, result.calibration, "xiangqi-turn-unconfirmed.jpg", trace)
            }
            if (_xiangqiRecognition.value.isExecutingMove) {
                saveXiangqiBoardDiagnostic(bitmap, result.calibration, "xiangqi-input-after.jpg", trace)
            }
            return result
        } finally { bitmap.recycle() }
    }

    private suspend fun saveXiangqiBoardDiagnostic(bitmap: Bitmap, c: XiangqiBoardCalibration, name: String, trace: XiangqiTrace) =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(application.filesDir, "diagnostics/$name")
                file.parentFile?.mkdirs()
                val padding = ((c.right - c.left) / 8 * 0.65).toInt()
                val left = (c.left.toInt() - padding).coerceAtLeast(0)
                val top = (c.top.toInt() - padding).coerceAtLeast(0)
                val right = (c.right.toInt() + padding + 1).coerceAtMost(bitmap.width)
                val bottom = (c.bottom.toInt() + padding + 1).coerceAtMost(bitmap.height)
                val crop = Bitmap.createBitmap(bitmap, left, top, right - left, bottom - top)
                try { file.outputStream().use { check(crop.compress(Bitmap.CompressFormat.JPEG, 95, it)) } }
                finally { if (crop !== bitmap) crop.recycle() }
                trace.event("diagnostic.saved", "file=$name crop=$left,$top,${right-left},${bottom-top} calibration=$c")
            }.onFailure { trace.failure("diagnostic.save", it) }
            Unit
        }

    private suspend fun captureXiangqiReference(
        mode: RunMode, pkg: String?, before: XiangqiRecognitionResult, trace: XiangqiTrace? = null,
    ): Pair<XiangqiBoardImage, XiangqiTurnCue?> =
        withContext(Dispatchers.Default) {
            val bitmap = captureXiangqiBitmap(mode, pkg)
            try {
                check(bitmap.width == before.calibration.sourceWidth && bitmap.height == before.calibration.sourceHeight)
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                if (trace != null && xiangqiCalibrations.resolve(mode, bitmap.width, bitmap.height, pixels, trace) != before.calibration) {
                    throw XiangqiFrameNotReady("Visible grid changed before input")
                }
                val image = XiangqiBoardImage.sample(
                    pixels, bitmap.width, bitmap.height, before.calibration)
                val cue = XiangqiTurnCueDetector.detect(
                    pixels, bitmap.width, bitmap.height, before.calibration, before.rows, before.redAtTopOnScreen)
                image to cue
            } finally { bitmap.recycle() }
        }

    private fun acceptXiangqiObservation(result: XiangqiRecognitionResult, trace: XiangqiTrace) {
        _xiangqiRecognition.update { old ->
            var session = old.session
            var side: Char? = null
            var defaultRed = false
            if (result.isComplete) {
                val turn = resolveXiangqiTurn(result, session, old.defaultRedTurn)
                side = turn.side
                defaultRed = turn.defaultRed
                if (turn.conflict) trace.event("position.conflict", "visualSide=${result.turnCue?.sideToMove}")
                session = if (turn.conflict) null else XiangqiGameSession.reconnect(session, result.rows, side,
                    newOpening = result.fenBoard == XiangqiRules.START_BOARD && result.turnCue == null)
                if (session?.initialFen != old.session?.initialFen || session?.historyKnown != old.session?.historyKnown) {
                    trace.event("position.rebased", "historyKnown=${session?.historyKnown} side=$side")
                }
            }
            val unchanged = result.isComplete && old.result?.isComplete == true &&
                result.rows == old.result.rows && side == old.analysis?.side
            trace.event("position", "side=$side defaultRed=$defaultRed player=${result.playerSide} visualTurn=${result.turnCue?.sideToMove} historyKnown=${session?.historyKnown}")
            old.copy(isRecognizing = false, result = result, session = session, detectedSide = side,
                historyError = null, error = null, boardChanged = !result.isComplete, defaultRedTurn = defaultRed,
                analysis = old.analysis.takeIf { unchanged }, analysisError = null)
        }
    }

    fun onSetXiangqiDifficulty(difficulty: XiangqiDifficulty) {
        if (xiangqiJob?.isCompleted == false || !_xiangqiRecognition.value.canChangeDifficulty ||
            difficulty == appSettingsManager.xiangqiDifficulty.value) return
        xiangqiHintWatchJob?.cancel()
        _xiangqiRecognition.update {
            it.copy(isSavingDifficulty = true, difficultySaveFailed = false, analysis = null, analysisError = null)
        }
        viewModelScope.launch {
            val trace = XiangqiTrace("difficulty")
            try {
                appSettingsManager.setXiangqiDifficulty(difficulty)
                // A completed DataStore edit can precede publication to the shared settings flow.
                checkNotNull(kotlinx.coroutines.withTimeoutOrNull(5_000L) {
                    appSettingsManager.xiangqiDifficulty.first { it == difficulty }
                })
                trace.event("engine.difficulty", "level=${difficulty.storedValue}")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                trace.failure("engine.difficulty", error)
                _xiangqiRecognition.update { it.copy(difficultySaveFailed = true) }
            } finally {
                _xiangqiRecognition.update { it.copy(isSavingDifficulty = false) }
            }
        }
    }

    fun onSetXiangqiTurn(side: Char) {
        val trace = XiangqiTrace("turn-correction")
        val corrected = if (xiangqiJob?.isCompleted == false) null else correctAssumedXiangqiTurn(_xiangqiRecognition.value, side)
        if (corrected == null) { trace.event("blocked", "reason=busy-or-confirmed-turn side=$side"); return }
        _xiangqiRecognition.value = corrected
        trace.event("turn.corrected", "side=$side historyKnown=false source=user inputSent=false")
    }

    fun onAnalyzeXiangqiBoard(side: Char) = launchXiangqiOperation("analyze") { trace ->
        analyzeXiangqiBoard(side, trace)
        if (appSettingsManager.runMode.value == RunMode.FOREGROUND && overlayController.isActive.value) {
            overlayController.onCloseControlPanel()
        }
    }

    private suspend fun analyzeXiangqiBoard(side: Char, trace: XiangqiTrace) {
        val state = _xiangqiRecognition.value
        val recognized = state.result?.takeIf { it.isComplete } ?: error("Incomplete board")
        check(!state.boardChanged)
        check(recognized.turnCue == null || recognized.turnCue.sideToMove == side) { "Visual turn disagrees with requested analysis" }
        val session = XiangqiGameSession.reconnect(state.session, recognized.rows, side) ?: error("Unknown turn")
        _xiangqiRecognition.update { it.copy(isAnalyzing = true, analysisError = null, analysis = null,
            session = session, detectedSide = side) }
        try {
            appSettingsManager.awaitLoaded()
            val difficulty = appSettingsManager.xiangqiDifficulty.value
            trace.event("engine.request", "side=$side historyKnown=${session.historyKnown} moves=${session.moves.size} level=${difficulty.storedValue}")
            val analysis = pikafishAnalyzer.analyze(session, difficulty = difficulty, trace = trace)
            check(analysis.difficulty == appSettingsManager.xiangqiDifficulty.value) { "Engine difficulty changed during analysis" }
            trace.event("engine.result", "move=${analysis.bestMove} depth=${analysis.depth} score=${analysis.score} rank=${analysis.candidateRank}")
            _xiangqiRecognition.update { it.copy(analysis = analysis) }
        } finally { _xiangqiRecognition.update { it.copy(isAnalyzing = false) } }
    }

    fun onExecuteXiangqiMove() = launchXiangqiOperation("execute") { trace ->
        withXiangqiGame { mode, pkg -> executeXiangqiMove(mode, pkg, trace) }
    }

    fun onAutoXiangqiMove(side: Char? = null) = launchXiangqiOperation("recognize-and-play") { trace ->
        check(!_xiangqiRecognition.value.inputUnverified) { "Previous input is unverified" }
        withXiangqiGame { mode, pkg ->
            observeStableXiangqiBoard(mode, pkg, trace)
            val currentSide = _xiangqiRecognition.value.detectedSide ?: side
            if (currentSide == null || currentSide != _xiangqiRecognition.value.result?.playerSide) {
                _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_auto_wait_turn)) }
                return@withXiangqiGame
            }
            analyzeXiangqiBoard(currentSide, trace)
            executeXiangqiMove(mode, pkg, trace)
        }
    }

    fun onStartAutoXiangqi(side: Char? = null) = startContinuousXiangqi(side, hintsOnly = false)

    fun onStartXiangqiHints(side: Char? = null) = startContinuousXiangqi(side, hintsOnly = true)

    private fun startContinuousXiangqi(side: Char?, hintsOnly: Boolean) = launchXiangqiOperation(
        if (hintsOnly) "auto-hints" else "auto-play", automatic = true, hintsOnly = hintsOnly,
    ) { trace ->
        check(!_xiangqiRecognition.value.inputUnverified) { "Previous input is unverified" }
        withXiangqiGame { mode, pkg ->
            if (mode == RunMode.FOREGROUND) overlayController.showXiangqiAutomationControl()
            observeStableXiangqiBoard(mode, pkg, trace)
            var first = true
            while (true) {
                currentCoroutineContext().ensureActive()
                val state = _xiangqiRecognition.value
                val result = state.result?.takeIf { it.isComplete } ?: error("Incomplete board")
                val currentSide = state.detectedSide ?: side.takeIf { first }
                first = false
                val legal = currentSide?.let { XiangqiRules.legalMoves(result.rows, it) }
                trace.event("auto.decision", "side=$currentSide player=${result.playerSide} legalMoves=${legal?.size} historyKnown=${state.session?.historyKnown} hintsOnly=$hintsOnly")
                if (currentSide == result.playerSide && !legal.isNullOrEmpty()) {
                    _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_auto_thinking)) }
                    try {
                        runXiangqiAutomaticTurn(hintsOnly,
                            analyze = { analyzeXiangqiBoard(currentSide, trace) },
                            execute = { executeXiangqiMove(mode, pkg, trace) })
                    } catch (error: Exception) {
                        if (!canRescanXiangqiBeforeInput(error, _xiangqiRecognition.value.inputUnverified)) throw error
                        trace.event("auto.rescan", "reason=${error.message} inputSent=false")
                        observeStableXiangqiBoard(mode, pkg, trace)
                        continue
                    }
                    if (hintsOnly) {
                        overlayController.setXiangqiCaptureActive(false)
                        _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_hint_wait_manual)) }
                        trace.event("hint.ready", "move=${_xiangqiRecognition.value.analysis?.bestMove} inputEnabled=false awaitingManualMove=true")
                    } else {
                        val current = _xiangqiRecognition.value
                        if (current.detectedSide == current.result?.playerSide) continue
                    }
                } else {
                    _xiangqiRecognition.update { it.copy(automationStatus = application.getString(
                        if (legal?.isEmpty() == true) R.string.xiangqi_auto_wait_new_board else R.string.xiangqi_auto_wait_turn)) }
                }
                val observed = _xiangqiRecognition.value.result ?: error("Missing board")
                do {
                    delay(500)
                    val reference = captureXiangqiReference(mode, pkg, observed)
                    val changed = observed.boardImage?.matches(reference.first) != true
                    val turnChanged = reference.second?.sideToMove?.let { it != _xiangqiRecognition.value.detectedSide } == true
                } while (!changed && !turnChanged)
                if (hintsOnly) {
                    trace.event("hint.board-changed", "oldRecommendationHidden=true inputEnabled=false")
                    _xiangqiRecognition.update { it.copy(analysis = null, boardChanged = true) }
                    overlayController.setXiangqiCaptureActive(true)
                    delay(150)
                }
                observeStableXiangqiBoard(mode, pkg, trace)
            }
        }
    }

    fun onStopAutoXiangqi(source: String) {
        val job = xiangqiJob?.takeUnless { it.isCompleted } ?: return
        xiangqiStopSource = source
        if (_xiangqiRecognition.value.isAutoHinting) _xiangqiRecognition.update { it.copy(analysis = null) }
        XiangqiTrace("auto-stop").event("requested", "source=$source inputUnverified=${_xiangqiRecognition.value.inputUnverified}")
        requestXiangqiStop(job, _xiangqiRecognition, application.getString(R.string.xiangqi_auto_stopped),
            application.getString(R.string.xiangqi_move_unverified))
    }

    private suspend fun observeStableXiangqiBoard(mode: RunMode, pkg: String?, trace: XiangqiTrace) {
        _xiangqiRecognition.update { it.copy(isRecognizing = true, analysis = null, automationStatus = null) }
        while (true) {
            val result = try {
                captureAndRecognizeXiangqi(mode, pkg, trace, stable = true)
            } catch (error: Exception) {
                if (!_xiangqiRecognition.value.isAutoPlaying ||
                    !canRescanXiangqiBeforeInput(error, _xiangqiRecognition.value.inputUnverified)) throw error
                trace.event("auto.paused", "reason=${if (error is XiangqiCalibrationRequired) "grid-unavailable" else "animation"} noInput=true")
                _xiangqiRecognition.update { it.copy(automationStatus = application.getString(
                    if (error is XiangqiCalibrationRequired) R.string.xiangqi_auto_wait_result else R.string.xiangqi_auto_wait_stable)) }
                delay(250)
                continue
            }
            if (result.isComplete) {
                acceptXiangqiObservation(result, trace)
                return
            }
            check(_xiangqiRecognition.value.isAutoPlaying) { "Incomplete or animated board" }
            trace.event("auto.paused", "reason=unconfirmed-board noInput=true")
            _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_auto_wait_result)) }
            delay(1000)
        }
    }

    private suspend fun executeXiangqiMove(mode: RunMode, pkg: String?, trace: XiangqiTrace) {
        check(!_xiangqiRecognition.value.isAutoHinting) { "Automatic input is disabled during continuous hints" }
        val started = SystemClock.uptimeMillis()
        val startedAtWall = System.currentTimeMillis()
        val state = _xiangqiRecognition.value
        val before = state.result?.takeIf { it.isComplete } ?: error("Incomplete board")
        val analysis = state.analysis ?: error("Missing analysis")
        val session = state.session ?: error("Unknown position")
        val move = XiangqiMove.parse(analysis.bestMove, before.rows, analysis.side) ?: error("Invalid move")
        check(!state.inputUnverified && !state.boardChanged && session.side == before.playerSide &&
            analysis.difficulty == appSettingsManager.xiangqiDifficulty.value && analysis.side == session.side &&
            session.rows == before.rows && session.positionCommand == analysis.positionCommand &&
            XiangqiRules.isLegal(before.rows, session.side, move)) { "Stale or unsafe recommendation" }
        _xiangqiRecognition.update { it.copy(isExecutingMove = true, moveError = null, moveVerified = false,
            automationStatus = application.getString(R.string.xiangqi_move_running)) }
        try {
            suspend fun verifyAndSend() {
                val (image, cue) = captureXiangqiReference(mode, pkg, before, trace)
                if (before.boardImage?.matches(image) != true ||
                    (cue != null && cue.sideToMove != session.side)) {
                    _xiangqiRecognition.update { it.copy(analysis = null, boardChanged = true) }
                    throw XiangqiFrameNotReady("Board or turn changed before input")
                }
                trace.event("verify.before", "visualMatch=true elapsedMs=${SystemClock.uptimeMillis() - started}")
                check(appSettingsManager.runMode.value == mode)
                val remote = if (mode == RunMode.BACKGROUND) RemoteServiceManager.getInstanceOrNull() else null
                val geometry = if (mode == RunMode.BACKGROUND) {
                    check(gameOnDisplay.value)
                    XiangqiDisplayGeometry.fromWire(withContext(Dispatchers.IO) { remote?.backgroundDisplayGeometry })
                        ?: error("Actual input display unavailable")
                } else null
                val targetCalibration = geometry?.map(before.calibration) ?: before.calibration
                val from = move.from.screenPoint(targetCalibration, before.redAtTopOnScreen)
                val to = move.to.screenPoint(targetCalibration, before.redAtTopOnScreen)
                trace.event("input.coordinates", "mode=$mode capture=${before.calibration.sourceWidth}x${before.calibration.sourceHeight} target=${targetCalibration.sourceWidth}x${targetCalibration.sourceHeight} display=$geometry from=$from to=$to move=${move.iccs}")
                currentCoroutineContext().ensureActive()
                check(analysis.difficulty == appSettingsManager.xiangqiDifficulty.value &&
                    _xiangqiRecognition.value.analysis == analysis) { "Recommendation changed before input" }
                _xiangqiRecognition.update { it.copy(inputUnverified = true) }
                if (mode == RunMode.FOREGROUND) {
                    AccessibilityHelperService.tapGameMove(pkg ?: error("Xiangqi package missing"), from.x, from.y, to.x, to.y, trace)
                } else {
                    checkNotNull(remote)
                    val expected = checkNotNull(geometry).toWire()
                    check(withContext(Dispatchers.IO) { remote.tapBackgroundGame(pkg, expected, from.x, from.y) }) { "Source touch rejected by input service" }
                    trace.event("input.source-completed", "systemAccepted=true holdMs=80 selectionWaitMs=220")
                    delay(220)
                    check(withContext(Dispatchers.IO) { remote.tapBackgroundGame(pkg, expected, to.x, to.y) }) { "Target touch rejected by input service" }
                    trace.event("input.target-completed", "systemAccepted=true holdMs=80")
                }
            }
            if (mode == RunMode.FOREGROUND) {
                overlayController.withXiangqiStatusCleared(before.calibration) { verifyAndSend() }
            } else verifyAndSend()
            val inputMs = SystemClock.uptimeMillis() - started
            trace.event("input.sent", "inputMs=$inputMs operationMs=${trace.elapsedMs} withinTwoSeconds=${inputMs <= 2000}")
            _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_auto_verifying)) }
            val expected = XiangqiRules.apply(before.rows, move)
            delay(350)
            val after = awaitXiangqiMoveConfirmation(before, move, session.side, trace,
                capture = {
                    try {
                        captureAndRecognizeXiangqi(mode, pkg, trace, stable = true).also { result ->
                            if (!result.isComplete) _xiangqiRecognition.update {
                                it.copy(automationStatus = application.getString(R.string.xiangqi_auto_wait_result))
                            }
                        }
                    } catch (error: XiangqiFrameNotReady) {
                        _xiangqiRecognition.update { it.copy(automationStatus = application.getString(R.string.xiangqi_auto_wait_stable)) }
                        throw error
                    }
                },
                stillUnchanged = {
                    val (image, cue) = captureXiangqiReference(mode, pkg, before)
                    val unchanged = before.boardImage?.matches(image) == true && cue?.lastMove == before.turnCue?.lastMove
                    trace.event("verify.unchanged", "freshFrameMatches=$unchanged lastMove=${cue?.lastMove?.iccs} inputNotRepeated=true")
                    unchanged
                })
            val opponent = if (session.side == 'w') 'b' else 'w'
            if (isObservedNewOpening(before, after) && after.rows != expected &&
                XiangqiRules.transition(expected, after.rows, opponent) == null) {
                val opening = XiangqiGameSession.opening(after.rows) ?: error("Missing opening")
                trace.event("pending.retired", "reason=observed-new-opening previousMove=${move.iccs} previousMoveVerified=false")
                _xiangqiRecognition.update { it.copy(result = after, session = opening, detectedSide = opening.side,
                    defaultRedTurn = false, historyError = null, analysis = null, moveVerified = false,
                    inputUnverified = false, boardChanged = false,
                    automationStatus = application.getString(R.string.xiangqi_auto_new_opening)) }
                return
            }
            val verified = session.observe(expected).observe(after.rows)
            _xiangqiRecognition.update { it.copy(result = after, session = verified, detectedSide = verified.side,
                historyError = null, analysis = null, moveVerified = true, inputUnverified = false, boardChanged = false, defaultRedTurn = false) }
            val totalMs = SystemClock.uptimeMillis() - started
            trace.event("complete", "verified=true inputMs=$inputMs totalMs=$totalMs withinTwoSeconds=${totalMs <= 2000}")
        } catch (error: Exception) {
            if (error !is CancellationException && _xiangqiRecognition.value.inputUnverified) withContext(Dispatchers.IO) {
                runCatching {
                    val source = File(application.filesDir, "diagnostics/xiangqi-input-after.jpg")
                    if (source.isFile && source.lastModified() >= startedAtWall) {
                        source.copyTo(File(source.parentFile, "xiangqi-input-unverified.jpg"), overwrite = true)
                        trace.event("diagnostic.saved", "file=xiangqi-input-unverified.jpg reason=unverified-input move=${move.iccs}")
                    }
                }.onFailure { trace.failure("diagnostic.preserve", it) }
            }
            throw error
        } finally {
            _xiangqiRecognition.update { it.copy(isExecutingMove = false,
                analysis = it.analysis.takeUnless { _ -> it.inputUnverified }) }
        }
    }

    private fun startXiangqiHintWatcher() {
        xiangqiHintWatchJob?.cancel()
        if (_xiangqiRecognition.value.analysis == null || _xiangqiRecognition.value.inputUnverified) return
        xiangqiHintWatchJob = viewModelScope.launch {
            val trace = XiangqiTrace("hint-watch")
            var changedSamples = 0
            while (_xiangqiRecognition.value.analysis != null) {
                delay(650)
                val mode = appSettingsManager.runMode.value
                val pkg = Packages["Xiangqi"]
                if (mode == RunMode.FOREGROUND && (!overlayController.canObserveXiangqi() ||
                    pkg == null || !AccessibilityHelperService.isGameInForeground(pkg))) continue
                val before = _xiangqiRecognition.value.result ?: break
                try {
                    val reference = captureXiangqiReference(mode, pkg, before)
                    val unchanged = before.boardImage?.matches(reference.first) == true
                    changedSamples = if (unchanged) 0 else changedSamples + 1
                    if (changedSamples < 2) continue
                    trace.event("board.changed", "recommendationHidden=true")
                    _xiangqiRecognition.update { it.copy(analysis = null, boardChanged = true) }
                    overlayController.setXiangqiCaptureActive(true)
                    try {
                        delay(150)
                        acceptXiangqiObservation(captureAndRecognizeXiangqi(mode, pkg, trace), trace)
                    } finally { overlayController.setXiangqiCaptureActive(false) }
                    break
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    trace.failure("watch", error)
                    _xiangqiRecognition.update { it.copy(analysis = null, boardChanged = true) }
                    break
                }
            }
        }
    }

    // ==================== Dialog ====================

    private fun showDialog(dialog: PanelDialogUiState) {
        _state.update { it.copy(dialog = dialog) }
    }

    fun onDialogDismiss() {
        pendingStart = null
        _state.update { it.copy(dialog = null) }
    }

    fun onDialogConfirm() {
        when (state.value.dialog?.confirmAction) {
            PanelDialogConfirmAction.DISMISS_ONLY -> {
                onDialogDismiss()
            }

            PanelDialogConfirmAction.CONFIRM_PENDING_START -> {
                val pending = pendingStart
                _state.update { it.copy(dialog = null) }
                pendingStart = null
                if (pending != null) {
                    launchManualStart(pending.context)
                }
            }

            PanelDialogConfirmAction.GO_LOG -> {
                onTabChange(PanelTab.LOG)
                onDialogDismiss()
            }

            PanelDialogConfirmAction.GO_LOG_AND_STOP -> {
                onTabChange(PanelTab.LOG)
                onDialogDismiss()
                viewModelScope.launch {
                    compositionService.stop()
                }
            }

            null -> Unit
        }
    }

    override fun onCleared() {
        xiangqiJob?.cancel()
        xiangqiHintWatchJob?.cancel()
        touchPreviewController.onClear()
        pikafishAnalyzer.close()
        super.onCleared()
    }
}
