package com.kerymov.ui_room.screens

import ModeSwitch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ExitToApp
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.constraintlayout.compose.ConstraintLayout
import androidx.constraintlayout.compose.Dimension
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kerymov.domain_room.models.RoomDisconnectReason
import com.kerymov.ui_common_speedcubing.models.EventUi
import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import com.kerymov.ui_common_speedcubing.models.ResultUi
import com.kerymov.ui_common_speedcubing.models.ScrambleUi
import com.kerymov.ui_common_speedcubing.models.SolveUi
import com.kerymov.ui_core.components.CustomAlertDialog
import com.kerymov.ui_core.components.CustomAlertDialogDefaults
import com.kerymov.ui_core.components.Divider
import com.kerymov.ui_core.components.ErrorCard
import com.kerymov.ui_core.components.TopAppBarInteractionItem
import com.kerymov.ui_core.components.TopAppBarItem
import com.kerymov.ui_core.components.TopBar
import com.kerymov.ui_core.models.SyncStatusUi
import com.kerymov.ui_core.theme.RoomsTheme
import com.kerymov.ui_core.theme.scramble
import com.kerymov.ui_core.utils.FadeSide
import com.kerymov.ui_core.utils.IconSource
import com.kerymov.ui_core.utils.LocalUser
import com.kerymov.ui_core.utils.fadingEdge
import com.kerymov.ui_room.components.InfoCard
import com.kerymov.ui_room.components.ScrambleImage
import com.kerymov.ui_room.components.SolveManagementButtons
import com.kerymov.ui_room.components.StatisticItem
import com.kerymov.ui_room.models.RoomDetailsUi
import com.kerymov.ui_room.models.RoomParticipantUi
import com.kerymov.ui_room.models.SettingsUi
import com.kerymov.ui_room.utils.EmptyTextToolbar
import com.kerymov.ui_room.utils.MAX_TIME_LENGTH
import com.kerymov.ui_room.utils.RESULT_PLACEHOLDER
import com.kerymov.ui_room.utils.ResultInfo
import com.kerymov.ui_room.utils.Statistic
import com.kerymov.ui_room.utils.StatisticManager
import com.kerymov.ui_room.utils.TimerRunnerState
import com.kerymov.ui_room.utils.TimerVisualTransformation
import com.kerymov.ui_room.utils.formatTimeFromMills
import com.kerymov.ui_room.utils.resultInWcaNotation
import com.kerymov.ui_room.utils.toWcaNotation
import com.kerymov.ui_room.viewModels.RoomUiState
import com.kerymov.ui_room.viewModels.RoomViewModel
import com.kerymov.ui_room.viewModels.TimerMode
import com.kerymov.ui_room.viewModels.WaitingStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class TimerVisualState {
    IDLE,
    PREPARING,
    READY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(
    modifier: Modifier = Modifier,
    onExit: () -> Unit,
    roomViewModel: RoomViewModel = viewModel(),
) {
    val roomUiState = roomViewModel.uiState.collectAsState()
    val liveTimerMillis = roomViewModel.liveTimerMillis.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    val resultsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val managementSheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        confirmValueChange = { targetValue ->
            !(targetValue == SheetValue.Hidden && roomUiState.value.isDeletingRoom)
        }
    )
    val topAppBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(canScroll = { false })

    val isConnectedToRoom by remember {
        derivedStateOf { roomUiState.value.disconnectReason == null }
    }

    DisposableEffect(view, isConnectedToRoom) {
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = isConnectedToRoom
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
        }
    }

    DisposableEffect(lifecycleOwner, roomViewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> roomViewModel.onAppBackgrounded()
                Lifecycle.Event.ON_START -> roomViewModel.onAppForegrounded()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler {
        when {
            roomUiState.value.disconnectReason != null -> {
                if (roomUiState.value.disconnectReason != RoomDisconnectReason.SESSION_EXPIRED) {
                    roomViewModel.leaveRoom(onExit)
                }
            }
            roomUiState.value.typingState.isInEditingMode -> {
                roomViewModel.toggleTypingEditingMode(false)
            }
            else -> {
                roomViewModel.toggleExitConfirmationDialog(true)
            }
        }
    }

    val isExitConfirmationDialogShown by remember {
        derivedStateOf { roomUiState.value.isExitConfirmationDialogShown }
    }

    val isResultsSheetOpen by remember {
        derivedStateOf { roomUiState.value.isResultsSheetOpen }
    }

    val isManagementSheetOpen by remember {
        derivedStateOf { roomUiState.value.isManagementSheetOpen }
    }

    val disconnectReason by remember {
        derivedStateOf { roomUiState.value.disconnectReason }
    }

    val isReconnecting by remember {
        derivedStateOf { roomUiState.value.isReconnecting }
    }

    val isCurrentUserAdmin by remember {
        derivedStateOf { roomUiState.value.isCurrentUserAdmin }
    }

    val isRoomDeleted by remember {
        derivedStateOf { roomUiState.value.isRoomDeleted }
    }

    LaunchedEffect(isRoomDeleted) {
        if (isRoomDeleted) {
            onExit()
        }
    }

    val isTimerActive by remember {
        derivedStateOf { roomUiState.value.timerState.runnerState == TimerRunnerState.ACTIVE }
    }

    val roomDetails by remember {
        derivedStateOf { roomUiState.value.roomDetails }
    }

    val errorMessage by remember {
        derivedStateOf { roomUiState.value.errorMessage }
    }

    val syncStatusUi by remember {
        derivedStateOf { roomUiState.value.syncStatusUi }
    }

    val topBarAlpha = animateFloatAsState(
        targetValue = if (!isTimerActive) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "topBarAlpha"
    )

    val blockingDialogProperties = remember {
        DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    }

    disconnectReason?.let { reason ->
        when (reason) {
            RoomDisconnectReason.SESSION_EXPIRED -> {
                CustomAlertDialog(
                    title = "Disconnected",
                    message = "You were automatically disconnected from the room due to inactivity. Reconnect to continue solving.",
                    onDismiss = { roomViewModel.leaveRoom(onExit) },
                    onConfirm = { roomViewModel.reconnect() },
                    dismissButtonText = "Leave",
                    confirmButtonText = if (isReconnecting) "Reconnecting..." else "Reconnect",
                    confirmEnabled = !isReconnecting,
                    colors = CustomAlertDialogDefaults.alertColors(
                        confirmButtonColor = MaterialTheme.colorScheme.primary,
                        dismissButtonColor = MaterialTheme.colorScheme.error
                    ),
                    properties = blockingDialogProperties
                )
            }

            RoomDisconnectReason.KICKED_BY_ADMIN,
            RoomDisconnectReason.ROOM_DELETED,
            RoomDisconnectReason.CONNECTED_ELSEWHERE -> {
                val (title, message) = when (reason) {
                    RoomDisconnectReason.KICKED_BY_ADMIN ->
                        "Removed from room" to "You have been removed from the room by the administrator."
                    RoomDisconnectReason.ROOM_DELETED ->
                        "Room closed" to "This room has been deleted."
                    RoomDisconnectReason.CONNECTED_ELSEWHERE ->
                        "Disconnected" to "You connected to another room from another session."
                    RoomDisconnectReason.SESSION_EXPIRED -> "" to ""
                }

                CustomAlertDialog(
                    title = title,
                    message = message,
                    onDismiss = { /* blocking dialog: user must tap OK */ },
                    onConfirm = { roomViewModel.leaveRoom(onExit) },
                    dismissButtonText = "",
                    confirmButtonText = "OK",
                    properties = blockingDialogProperties
                )
            }
        }
    }

    if (isExitConfirmationDialogShown && disconnectReason == null) {
        CustomAlertDialog(
            title = "Leave the room",
            message = "Do you really want to leave the room?",
            onDismiss = { roomViewModel.toggleExitConfirmationDialog(false) },
            onConfirm = {
                roomViewModel.toggleExitConfirmationDialog(false)
                roomViewModel.leaveRoom(onExit)
            },
            dismissButtonText = "Cancel",
            confirmButtonText = "Leave",
            colors = CustomAlertDialogDefaults.alertColors(
                confirmButtonColor = MaterialTheme.colorScheme.error
            )
        )
    }

    if (isResultsSheetOpen && disconnectReason == null) {
        val currentState = roomUiState.value
        RoomResultsBottomSheet(
            sheetState = resultsSheetState,
            onDismissRequest = {
                roomViewModel.toggleResultsSheet(false)
            },
            participants = currentState.resultsParticipants,
            solves = currentState.solves,
            hasMoreHistory = currentState.hasMoreHistory,
            isLoadingHistory = currentState.isLoadingHistory,
            onLoadOlderSolves = roomViewModel::loadOlderSolves,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (isManagementSheetOpen && isCurrentUserAdmin && disconnectReason == null) {
        val currentState = roomUiState.value
        RoomManagementBottomSheet(
            sheetState = managementSheetState,
            roomName = roomDetails.name,
            usersLimit = roomDetails.settings.usersLimit,
            participants = currentState.connectedParticipants,
            currentUserUid = currentState.currentUserUid,
            isForcingNewRound = currentState.isForcingNewRound,
            isDeletingRoom = currentState.isDeletingRoom,
            onForceNewRound = roomViewModel::forceNewRound,
            onTransferAdminRights = roomViewModel::transferAdminRights,
            onRemoveUser = roomViewModel::removeUser,
            onDeleteRoom = roomViewModel::deleteRoom,
            onDismissRequest = { roomViewModel.toggleManagementSheet(false) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    Scaffold(
        topBar = {
            val actions = buildList {
                if (isCurrentUserAdmin) {
                    add(
                        TopAppBarInteractionItem(
                            icon = Icons.Rounded.ManageAccounts,
                            onClick = {
                                if (!isTimerActive) {
                                    roomViewModel.toggleManagementSheet(true)
                                }
                            }
                        )
                    )
                }
                add(
                    TopAppBarInteractionItem(
                        icon = Icons.Rounded.Timeline,
                        onClick = {
                            if (!isTimerActive) {
                                roomViewModel.toggleResultsSheet(true)
                            }
                        }
                    )
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                TopBar(
                    item = TopAppBarItem(
                        title = "${roomDetails.name} - ${roomDetails.settings.event.shortName}",
                        navigationItem = TopAppBarInteractionItem(
                            icon = Icons.AutoMirrored.Rounded.ExitToApp,
                            onClick = {
                                if (!isTimerActive) {
                                    roomViewModel.toggleExitConfirmationDialog(true)
                                }
                            }
                        ),
                        actions = actions,
                    ),
                    syncStatus = if (isTimerActive || disconnectReason != null) {
                        SyncStatusUi.Hidden
                    } else {
                        syncStatusUi
                    },
                    scrollBehaviour = topAppBarScrollBehavior,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = topBarAlpha.value }
                )

                if (isTimerActive) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { roomViewModel.stopTimer() })
                            }
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0.dp),
        containerColor = MaterialTheme.colorScheme.background,
        contentColor = contentColorFor(MaterialTheme.colorScheme.background),
        modifier = Modifier.fillMaxSize()
    ) { contentPadding ->
        Box(
            modifier = modifier
                .padding(contentPadding)
                .navigationBarsPadding()
                .fillMaxSize()
        ) {
            Content(
                state = roomUiState,
                liveTimerMillis = liveTimerMillis,
                onTimerStart = roomViewModel::startTimer,
                onTimerStop = roomViewModel::stopTimer,
                onTimerReset = roomViewModel::resetTimer,
                onTypingTimeTextChange = roomViewModel::updateTypingInputTimeText,
                onToggleTypingEditingMode = roomViewModel::toggleTypingEditingMode,
                onUpdatePenalty = roomViewModel::updatePenalty,
                onSendResultClick = roomViewModel::sendSolveResult,
                onShowResultsClick = roomViewModel::toggleResultsSheet,
                onToggleTimerMode = roomViewModel::toggleTimerMode,
                onToggleActionButtonsVisibility = roomViewModel::toggleActionButtonsVisibility,
                modifier = Modifier.fillMaxSize()
            )

            errorMessage?.let { message ->
                ErrorCard(
                    text = message,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(12.dp)
                        .clickable { roomViewModel.clearError() }
                )
            }
        }
    }
}

@Composable
private fun Content(
    state: State<RoomUiState>,
    liveTimerMillis: State<Long> = remember { mutableStateOf(0L) },
    onTimerStart: () -> Unit,
    onTimerStop: () -> Unit,
    onTimerReset: () -> Unit,
    onTypingTimeTextChange: (value: String) -> Unit,
    onToggleTypingEditingMode: (isEditing: Boolean) -> Unit,
    onUpdatePenalty: (penalty: PenaltyUi) -> Unit,
    onShowResultsClick: (isShown: Boolean) -> Unit,
    onSendResultClick: () -> Unit,
    onToggleTimerMode: (mode: TimerMode) -> Unit,
    onToggleActionButtonsVisibility: (isVisible: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val visibilityEnterTransition = remember {
        fadeIn(animationSpec = spring(stiffness = Spring.StiffnessMedium))
    }
    val visibilityExitTransition = remember {
        fadeOut(animationSpec = spring(stiffness = Spring.StiffnessMedium))
    }

    val defaultTimerColor = MaterialTheme.colorScheme.onBackground
    val preparationColor = Color.Red
    val readyTimerColor = Color.Green
    val disabledTimerColor = MaterialTheme.colorScheme.onBackground.copy(0.5f)
    val timerVisualState = remember { mutableStateOf(TimerVisualState.IDLE) }

    val uiState = state.value
    val timerFormattedTime = remember {
        derivedStateOf { state.value.timerState.formattedTime }
    }
    val timerPenalty = remember {
        derivedStateOf { state.value.timerState.penalty }
    }
    val timerRunnerState = uiState.timerState.runnerState
    val disconnectReason = uiState.disconnectReason
    val isWaitingForNewScramble = uiState.isWaitingForNewScramble
    val waitingStatus = uiState.waitingStatus
    val isActionButtonsVisible = uiState.isActionButtonsVisible
    val isCurrentRoundReady = uiState.isCurrentRoundReady
    val currentSolve = uiState.currentSolve
    val solves = uiState.solves
    val currentUserUid = uiState.currentUserUid
    val acknowledgedUsersCount = uiState.acknowledgedUsersCount
    val requiredAckUsersCount = uiState.requiredAckUsersCount
    val timerMode = uiState.timerMode
    val typingState = uiState.typingState

    val isTimerActive = timerRunnerState == TimerRunnerState.ACTIVE
    val isTimerEnabled = disconnectReason == null &&
        !isWaitingForNewScramble &&
        timerRunnerState != TimerRunnerState.STOPPED
    val isTypingEditing = timerMode == TimerMode.TYPING && typingState.isInEditingMode

    val timerTextColorState = remember(defaultTimerColor, disabledTimerColor, isWaitingForNewScramble) {
        derivedStateOf {
            if (isWaitingForNewScramble) {
                disabledTimerColor
            } else {
                when (timerVisualState.value) {
                    TimerVisualState.IDLE -> defaultTimerColor
                    TimerVisualState.PREPARING -> preparationColor
                    TimerVisualState.READY -> readyTimerColor
                }
            }
        }
    }

    val chromeAlpha = animateFloatAsState(
        targetValue = if (!isTimerActive) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "chromeAlpha"
    )
    val bottomToolbarAlpha = animateFloatAsState(
        targetValue = if (!isTimerActive && !isTypingEditing) 1f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "bottomToolbarAlpha"
    )

    var isTimerPressed by rememberSaveable { mutableStateOf(false) }
    val timerPreparationCoroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeAboveNavBarDp = with(density) { (imeBottomPx - navBarBottomPx).coerceAtLeast(0).toDp() }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val resultsListState = rememberLazyListState()

    val localUser = LocalUser.current
    val effectiveUserUid = currentUserUid.ifBlank { localUser?.uid.orEmpty() }
    val localUsername = localUser?.username

    val userStatistic = remember(solves, effectiveUserUid, localUsername) {
        val resultsInfo = solves.flatMap { solve ->
            solve.results.mapNotNull { result ->
                val matchesUser = if (effectiveUserUid.isNotBlank() && result.userUid.isNotBlank()) {
                    result.userUid == effectiveUserUid
                } else {
                    result.userName == localUsername
                }
                if (matchesUser) {
                    ResultInfo(time = result.time, isDnf = result.penalty == PenaltyUi.DNF)
                } else {
                    null
                }
            }
        }
        StatisticManager.getStatistic(resultsInfo)
    }

    BoxWithConstraints(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(
                isTimerEnabled,
                isTimerActive,
                timerMode,
                typingState.isInEditingMode
            ) {
                if (!isTimerEnabled) return@pointerInput

                detectTapGestures(
                    onPress = { _ ->
                        if (isTimerActive || timerMode == TimerMode.TYPING) return@detectTapGestures

                        isTimerPressed = true
                        timerVisualState.value = TimerVisualState.PREPARING
                        val pressStartTime = System.currentTimeMillis()

                        val preparationJob = timerPreparationCoroutineScope.launch {
                            delay(500)
                            if (isTimerPressed) {
                                timerVisualState.value = TimerVisualState.READY
                            }
                        }

                        try {
                            awaitRelease()

                            isTimerPressed = false
                            timerVisualState.value = TimerVisualState.IDLE
                            preparationJob.cancel()

                            val pressingDuration = System.currentTimeMillis() - pressStartTime
                            if (pressingDuration > 500) {
                                onTimerReset()
                                onTimerStart()
                            }
                        } catch (_: Exception) {
                            isTimerPressed = false
                            timerVisualState.value = TimerVisualState.IDLE
                            onTimerReset()
                            preparationJob.cancel()
                        }
                    },
                    onTap = {
                        when (timerMode) {
                            TimerMode.TIMER -> {
                                if (!isTimerActive) return@detectTapGestures

                                onTimerStop()
                            }

                            TimerMode.TYPING -> {
                                onToggleTypingEditingMode(!typingState.isInEditingMode)
                            }
                        }
                    },
                )
            }
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
    ) {
        LaunchedEffect(
            timerRunnerState,
            typingState.isInEditingMode,
            typingState.inputTimeText,
            isWaitingForNewScramble,
            disconnectReason,
            timerMode
        ) {
            val shouldShowButtons = disconnectReason == null &&
                !isWaitingForNewScramble && when (timerMode) {
                TimerMode.TIMER -> timerRunnerState == TimerRunnerState.STOPPED
                TimerMode.TYPING -> !typingState.isInEditingMode && typingState.inputTimeText.isNotBlank()
            }
            onToggleActionButtonsVisibility(shouldShowButtons)
        }

        val solveViewHeight = 64.dp
        val spaceBelowCenteredSolve = ((maxHeight - solveViewHeight) / 2).coerceAtLeast(0.dp)
        val keyboardOverlapShift = if (timerMode == TimerMode.TYPING) {
            (imeAboveNavBarDp + 16.dp - spaceBelowCenteredSolve).coerceIn(0.dp, spaceBelowCenteredSolve)
        } else {
            0.dp
        }

        ConstraintLayout(
            modifier = Modifier.fillMaxSize()
        ) {
            val (
                topToolbar,
                scrambleView,
                currentSolveView,
                solveManagementButtons,
                bottomToolbar,
            ) = createRefs()

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .constrainAs(topToolbar) {
                        top.linkTo(parent.top)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.fillToConstraints
                    }
                    .graphicsLayer { alpha = chromeAlpha.value }
            ) {
                ModeSwitch(
                    checked = timerMode == TimerMode.TYPING,
                    onCheckedChange = {
                        val mode = if (timerMode == TimerMode.TYPING) {
                            TimerMode.TIMER
                        } else {
                            TimerMode.TYPING
                        }
                        onToggleTimerMode(mode)
                    },
                    leftIcon = IconSource.Vector(Icons.Rounded.Timer),
                    rightIcon = IconSource.Vector(Icons.Rounded.Keyboard),
                    leftContentDescription = "Timer Mode",
                    rightContentDescription = "Manual Mode",
                    enabled = disconnectReason == null && !isTimerActive && !typingState.isInEditingMode,
                    modifier = Modifier.height(48.dp)
                )

                CurrentSolveResults(
                    participants = uiState.connectedParticipants,
                    results = currentSolve?.results ?: emptyList(),
                    listState = resultsListState,
                    enabled = !isTimerActive,
                    onShowResultsClick = { onShowResultsClick(true) },
                    modifier = Modifier
                        .height(48.dp)
                        .weight(1f)
                )
            }

            ScrambleView(
                scramble = currentSolve?.scramble,
                waitingStatus = waitingStatus,
                acknowledgedUsersCount = acknowledgedUsersCount,
                requiredAckUsersCount = requiredAckUsersCount,
                scrollEnabled = !isTimerActive,
                modifier = Modifier
                    .constrainAs(scrambleView) {
                        top.linkTo(topToolbar.bottom, margin = 8.dp)
                        bottom.linkTo(currentSolveView.top, margin = 8.dp)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.fillToConstraints
                        height = Dimension.fillToConstraints
                    }
                    .graphicsLayer { alpha = chromeAlpha.value }
            )

            // Fixed 64.dp container height across both Timer and Manual modes prevents vertical shift of ScrambleView.
            // When the soft keyboard approaches/overlaps the centered input, lift it just enough to keep 16.dp clearance.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(solveViewHeight)
                    .constrainAs(currentSolveView) {
                        top.linkTo(parent.top)
                        bottom.linkTo(parent.bottom, margin = keyboardOverlapShift * 2)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                    }
            ) {
                when (timerMode) {
                    TimerMode.TIMER -> TimerSolveView(
                        isTimerActive = isTimerActive,
                        liveTimerMillis = liveTimerMillis,
                        formattedTime = timerFormattedTime,
                        penalty = timerPenalty,
                        textColor = timerTextColorState,
                        modifier = Modifier.fillMaxSize()
                    )

                    TimerMode.TYPING -> {
                        LaunchedEffect(typingState.isInEditingMode) {
                            keyboard?.let {
                                if (typingState.isInEditingMode) {
                                    focusRequester.requestFocus()
                                    focusRequester.captureFocus()
                                    it.show()
                                } else {
                                    focusManager.clearFocus()
                                    it.hide()
                                }
                            }
                        }

                        TypingSolveView(
                            formattedTime = typingState.formattedTime,
                            rawInputTime = typingState.inputTimeText,
                            onTimeChange = {
                                val newText = it.filter { symbol -> symbol.isDigit() }
                                if (newText.length <= MAX_TIME_LENGTH) onTypingTimeTextChange(it)
                            },
                            isEditing = typingState.isInEditingMode,
                            onDone = {
                                onToggleTypingEditingMode(false)
                            },
                            penalty = typingState.penalty,
                            textColor = if (isWaitingForNewScramble || (!typingState.isInEditingMode && typingState.inputTimeText.isBlank())) {
                                disabledTimerColor
                            } else {
                                defaultTimerColor
                            },
                            focusManager = focusManager,
                            modifier = Modifier.focusRequester(focusRequester)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isActionButtonsVisible,
                enter = visibilityEnterTransition,
                exit = visibilityExitTransition,
                modifier = Modifier
                    .constrainAs(solveManagementButtons) {
                        top.linkTo(currentSolveView.bottom, margin = 8.dp)
                        bottom.linkTo(bottomToolbar.top, margin = 8.dp)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.wrapContent
                        verticalBias = 0f
                    }
            ) {
                SolveManagementButtons(
                    penalty = when (timerMode) {
                        TimerMode.TIMER -> timerPenalty.value
                        TimerMode.TYPING -> typingState.penalty
                    },
                    onPenaltyChange = { penalty ->
                        onUpdatePenalty(penalty)
                    },
                    onSendResultClick = {
                        onSendResultClick()
                    }
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                modifier = Modifier
                    .height(IntrinsicSize.Min)
                    .constrainAs(bottomToolbar) {
                        top.linkTo(currentSolveView.bottom)
                        bottom.linkTo(parent.bottom)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.fillToConstraints
                        verticalBias = 1f
                    }
                    .graphicsLayer { alpha = bottomToolbarAlpha.value }
            ) {
                InfoCard(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                ) {
                    val visibleSvg = if (isCurrentRoundReady) {
                        currentSolve?.scramble?.imageSvg
                    } else {
                        null
                    }

                    ScrambleImage(
                        svg = visibleSvg,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                InfoCard(
                    modifier = Modifier
                        .fillMaxHeight()
                        .weight(1f)
                ) {
                    UserStatistics(
                        statistic = userStatistic,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun TimerSolveView(
    isTimerActive: Boolean,
    liveTimerMillis: State<Long>,
    formattedTime: State<String>,
    penalty: State<PenaltyUi>,
    textColor: State<Color>,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.displayMedium
) {
    val textMeasurer = rememberTextMeasurer()

    Box(
        modifier = modifier
            .drawWithCache {
                val timeText = if (isTimerActive) {
                    liveTimerMillis.value.formatTimeFromMills()
                } else {
                    formattedTime.value
                }
                val timeWithPenalty = when (penalty.value) {
                    PenaltyUi.DNF -> "DNF"
                    PenaltyUi.PLUS_TWO -> "$timeText+"
                    PenaltyUi.NO_PENALTY -> timeText
                }
                val currentTextColor = textColor.value

                val textResult = textMeasurer.measure(
                    text = timeWithPenalty,
                    style = textStyle
                )

                onDrawBehind {
                    drawText(
                        textMeasurer = textMeasurer,
                        text = AnnotatedString(
                            text = timeWithPenalty,
                            spanStyle = SpanStyle(
                                color = currentTextColor
                            )
                        ),
                        style = textStyle,
                        maxLines = 1,
                        topLeft = Offset(
                            x = (size.width - textResult.size.width) / 2,
                            y = (size.height - textResult.size.height) / 2
                        ),
                    )
                }
            }
    )
}

@Composable
private fun TypingSolveView(
    formattedTime: String,
    rawInputTime: String,
    onTimeChange: (String) -> Unit,
    isEditing: Boolean,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    penalty: PenaltyUi = PenaltyUi.NO_PENALTY,
    textColor: Color = MaterialTheme.colorScheme.onBackground,
    focusManager: FocusManager = LocalFocusManager.current
) = DisableSelection {
    CompositionLocalProvider(
        LocalTextToolbar provides EmptyTextToolbar
    ) {
        if (isEditing) {
            BasicTextField(
                value = TextFieldValue(text = rawInputTime, selection = TextRange(rawInputTime.length)),
                onValueChange = { onTimeChange(it.text) },
                visualTransformation = TimerVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        focusManager.clearFocus()
                        onDone()
                    }
                ),
                readOnly = false,
                enabled = true,
                singleLine = true,
                textStyle = MaterialTheme.typography.displayMedium.copy(
                    textAlign = TextAlign.Center,
                    color = textColor,
                ),
                modifier = modifier.wrapContentSize()
            )
        } else {
            Text(
                text = when (penalty) {
                    PenaltyUi.DNF -> "DNF"
                    PenaltyUi.PLUS_TWO -> "$formattedTime+"
                    PenaltyUi.NO_PENALTY -> formattedTime
                },
                style = MaterialTheme.typography.displayMedium.copy(
                    textAlign = TextAlign.Center,
                    color = textColor
                ),
                modifier = modifier.wrapContentSize()
            )
        }
    }
}

@Composable
private fun CurrentSolveResults(
    participants: List<RoomParticipantUi>,
    results: List<ResultUi>,
    listState: LazyListState,
    enabled: Boolean,
    onShowResultsClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) {
    val (resultsByUid, resultsByName, legacyResultsByName) = remember(results) {
        val byUid = HashMap<String, ResultUi>(results.size)
        val byName = HashMap<String, ResultUi>(results.size)
        val legacyByName = HashMap<String, ResultUi>()
        results.forEach { res ->
            if (res.userUid.isNotBlank()) {
                byUid[res.userUid] = res
            } else if (res.userName.isNotBlank()) {
                legacyByName[res.userName] = res
            }
            if (res.userName.isNotBlank()) {
                byName[res.userName] = res
            }
        }
        Triple(byUid, byName, legacyByName)
    }

    LazyRow(
        state = listState,
        userScrollEnabled = enabled,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(shape)
            .background(color = MaterialTheme.colorScheme.onPrimary)
            .fadingEdge(
                FadeSide.LEFT,
                color = MaterialTheme.colorScheme.onPrimary,
                width = 16.dp,
                spec = tween(200),
                isVisible = listState.canScrollBackward
            )
            .fadingEdge(
                FadeSide.RIGHT,
                color = MaterialTheme.colorScheme.onPrimary,
                width = 16.dp,
                spec = tween(200),
                isVisible = listState.canScrollForward
            )
            .clickable(enabled = enabled) {
                onShowResultsClick()
            }
    ) {
        items(
            items = participants,
            key = { it.uid.ifBlank { it.username } }
        ) { participant ->
            val result = if (participant.uid.isNotBlank()) {
                resultsByUid[participant.uid] ?: legacyResultsByName[participant.username]
            } else {
                resultsByName[participant.username]
            }
            val (time, penalty) = result?.time to result?.penalty

            val formattedResult = time?.let {
                resultInWcaNotation(it, penalty ?: PenaltyUi.NO_PENALTY)
            } ?: RESULT_PLACEHOLDER

            ResultPill(
                username = participant.username,
                result = formattedResult,
                isAdmin = participant.isAdmin
            )
        }
    }
}

@Composable
private fun ResultPill(
    username: String,
    result: String,
    isAdmin: Boolean = false
) = Surface(
    shape = RoundedCornerShape(100),
    border = BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outline
    ),
    color = MaterialTheme.colorScheme.background.copy(alpha = 0.6f),
    contentColor = MaterialTheme.colorScheme.onBackground,
    modifier = Modifier
        .height(32.dp)
        .widthIn(min = 104.dp)
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        modifier = Modifier
            .fillMaxHeight()
            .padding(horizontal = 10.dp)
    ) {
        if (isAdmin) {
            Icon(
                imageVector = Icons.Rounded.Star,
                contentDescription = "Admin",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = "$username: $result",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ScrambleView(
    scramble: ScrambleUi?,
    waitingStatus: WaitingStatus,
    acknowledgedUsersCount: Int,
    requiredAckUsersCount: Int,
    scrollEnabled: Boolean,
    modifier: Modifier = Modifier,
    contentColor: Color = contentColorFor(backgroundColor = MaterialTheme.colorScheme.background)
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val scrollState = rememberScrollState()

    LaunchedEffect(scramble?.scramble) {
        scrollState.scrollTo(0)
    }

    val isScrambleVisible = scramble != null && waitingStatus == WaitingStatus.NONE

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clipToBounds()
            .fadingEdge(
                FadeSide.TOP,
                color = backgroundColor,
                width = 16.dp,
                spec = tween(200),
                isVisible = isScrambleVisible && scrollState.canScrollBackward
            )
            .fadingEdge(
                FadeSide.BOTTOM,
                color = backgroundColor,
                width = 24.dp,
                spec = tween(200),
                isVisible = isScrambleVisible && scrollState.canScrollForward
            )
    ) {
        when {
            scramble == null || waitingStatus == WaitingStatus.LOADING_SCRAMBLE -> {
                Text(
                    text = "Waiting for a scramble...",
                    style = MaterialTheme.typography.scramble,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            waitingStatus == WaitingStatus.SYNCING_SCRAMBLE -> {
                val progressText = if (requiredAckUsersCount > 0) {
                    "Syncing scramble ($acknowledgedUsersCount/$requiredAckUsersCount)..."
                } else {
                    "Syncing scramble..."
                }
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.scramble,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            waitingStatus == WaitingStatus.WAITING_FOR_OTHERS -> {
                Text(
                    text = "Waiting for other participants...",
                    style = MaterialTheme.typography.scramble,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            else -> {
                val scrambleText = scramble.scramble.replace(" ", " ".repeat(2))
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState, enabled = scrollEnabled)
                ) {
                    Text(
                        text = scrambleText,
                        style = MaterialTheme.typography.scramble,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun UserStatistics(
    statistic: Statistic,
    modifier: Modifier = Modifier
) = Column(
    modifier = modifier.padding(8.dp)
) {
    val defaultRowModifier = Modifier.weight(1f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        StatisticItem(
            label = "best",
            value = statistic.bestTime.toWcaNotation(),
            modifier = defaultRowModifier
        )
        Spacer(Modifier.width(2.dp))
        StatisticItem(
            label = "worst",
            value = statistic.worstTime.toWcaNotation(),
            modifier = defaultRowModifier
        )
    }
    Divider(
        orientation = Orientation.Horizontal,
        modifier = Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
    )
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        StatisticItem(
            label = "ao5",
            value = statistic.averageOfFive.toWcaNotation(),
            modifier = defaultRowModifier
        )
        Spacer(Modifier.width(2.dp))
        StatisticItem(
            label = "ao12",
            value = statistic.averageOfTwelve.toWcaNotation(),
            modifier = defaultRowModifier
        )
    }
    Divider(
        orientation = Orientation.Horizontal,
        modifier = Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
    )
    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        StatisticItem(
            label = "ao100",
            value = statistic.averageOfHundred.toWcaNotation(),
            modifier = defaultRowModifier
        )
        Spacer(Modifier.width(2.dp))
        StatisticItem(
            label = "mean",
            value = statistic.mean.toWcaNotation(),
            modifier = defaultRowModifier
        )
    }
}

@Preview
@Composable
private fun PreviewRoomScreenContent() {
    val scramble =
        "F2 D2 L2 D U2 R2 U' B2 R2 F' D' F R' U B' U F' U2"

    RoomsTheme {
        val roomUiState = remember {
            mutableStateOf(
                RoomUiState(
                    roomDetails = RoomDetailsUi(
                        id = "Test",
                        name = "Test",
                        administratorUid = "admin-uid",
                        administratorName = "admin",
                        cachedScrambles = emptyList(),
                        connectedUserNames = listOf("admin"),
                        wasOnceConnectedUserNames = listOf("admin"),
                        solves = emptyList(),
                        settings = SettingsUi(event = EventUi.THREE_BY_THREE)
                    ),
                    currentUserUid = "admin-uid",
                    currentSolve = SolveUi(
                        solveNumber = 2,
                        scramble = ScrambleUi(scramble = scramble, imageSvg = null),
                        results = listOf(
                            ResultUi("admin-uid", "admin", 9830, PenaltyUi.PLUS_TWO),
                            ResultUi("user-uid", "user", 10023, PenaltyUi.NO_PENALTY)
                        )
                    ),
                    isWaitingForNewScramble = false,
                    waitingStatus = WaitingStatus.NONE,
                    isCurrentRoundReady = true,
                    connectedParticipants = listOf(
                        RoomParticipantUi("admin-uid", "admin", isAdmin = true),
                        RoomParticipantUi("user-uid", "user", isAdmin = false)
                    ),
                    solves = emptyList()
                )
            )
        }
        Content(
            state = roomUiState,
            onTimerStart = { },
            onTimerStop = { },
            onTimerReset = { },
            onTypingTimeTextChange = { },
            onToggleTypingEditingMode = { },
            onUpdatePenalty = { },
            onShowResultsClick = { _ -> },
            onSendResultClick = { },
            onToggleTimerMode = { },
            onToggleActionButtonsVisibility = { },
            modifier = Modifier.fillMaxSize()
        )
    }
}
