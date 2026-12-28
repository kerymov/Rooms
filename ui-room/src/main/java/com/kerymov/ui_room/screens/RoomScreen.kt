package com.kerymov.ui_room.screens

import ModeSwitch
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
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
import com.kerymov.ui_room.utils.StatisticManager
import com.kerymov.ui_room.utils.TimerRunnerState
import com.kerymov.ui_room.utils.TimerVisualTransformation
import com.kerymov.ui_room.utils.resultInWcaNotation
import com.kerymov.ui_room.utils.toWcaNotation
import com.kerymov.ui_room.viewModels.RoomUiState
import com.kerymov.ui_room.viewModels.RoomViewModel
import com.kerymov.ui_room.viewModels.TimerMode
import com.kerymov.ui_room.viewModels.WaitingStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomScreen(
    modifier: Modifier = Modifier,
    onExit: () -> Unit,
    roomViewModel: RoomViewModel = viewModel(),
) {
    val roomUiState = roomViewModel.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    val resultsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val managementSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

    DisposableEffect(lifecycleOwner) {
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
        RoomResultsBottomSheet(
            sheetState = resultsSheetState,
            onDismissRequest = {
                roomViewModel.toggleResultsSheet(false)
            },
            participants = roomUiState.value.resultsParticipants,
            solves = roomUiState.value.solves,
            hasMoreHistory = roomUiState.value.hasMoreHistory,
            isLoadingHistory = roomUiState.value.isLoadingHistory,
            onLoadOlderSolves = roomViewModel::loadOlderSolves,
            modifier = Modifier.fillMaxSize()
        )
    }

    if (isManagementSheetOpen && roomUiState.value.isCurrentUserAdmin && disconnectReason == null) {
        RoomManagementBottomSheet(
            sheetState = managementSheetState,
            roomName = roomUiState.value.roomDetails.name,
            usersLimit = roomUiState.value.roomDetails.settings.usersLimit,
            participants = roomUiState.value.connectedParticipants,
            currentUserUid = roomUiState.value.currentUserUid,
            isForcingNewRound = roomUiState.value.isForcingNewRound,
            onForceNewRound = roomViewModel::forceNewRound,
            onTransferAdminRights = roomViewModel::transferAdminRights,
            onRemoveUser = roomViewModel::removeUser,
            onDismissRequest = { roomViewModel.toggleManagementSheet(false) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    Scaffold(
        topBar = {
            if (roomUiState.value.timerState.runnerState != TimerRunnerState.ACTIVE) {
                val actions = buildList {
                    if (roomUiState.value.isCurrentUserAdmin) {
                        add(
                            TopAppBarInteractionItem(
                                icon = Icons.Rounded.ManageAccounts,
                                onClick = {
                                    roomViewModel.toggleManagementSheet(true)
                                }
                            )
                        )
                    }
                    add(
                        TopAppBarInteractionItem(
                            icon = Icons.Rounded.Timeline,
                            onClick = {
                                roomViewModel.toggleResultsSheet(true)
                            }
                        )
                    )
                }

                TopBar(
                    item = TopAppBarItem(
                        title = "${roomUiState.value.roomDetails.name} - ${roomUiState.value.roomDetails.settings.event.shortName}",
                        navigationItem = TopAppBarInteractionItem(
                            icon = Icons.AutoMirrored.Rounded.ExitToApp,
                            onClick = {
                                roomViewModel.toggleExitConfirmationDialog(true)
                            }
                        ),
                        actions = actions,
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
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

            roomUiState.value.errorMessage?.let { message ->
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
    val visibilityEnterTransition = fadeIn(
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
    )
    val visibilityExitTransition = fadeOut(
        animationSpec = spring(stiffness = Spring.StiffnessMedium)
    )

    val defaultTimerColor = MaterialTheme.colorScheme.onBackground
    val preparationColor = Color.Red
    val readyTimerColor = Color.Green
    val disabledTimerColor = MaterialTheme.colorScheme.onBackground.copy(0.5f)
    val timerColor = remember { mutableStateOf(defaultTimerColor) }

    val timerFormattedTime = remember {
        derivedStateOf { state.value.timerState.formattedTime }
    }
    val timerPenalty = remember {
        derivedStateOf { state.value.timerState.penalty }
    }
    val isTimerEnabled by remember {
        derivedStateOf {
            state.value.disconnectReason == null &&
                !state.value.isWaitingForNewScramble &&
                state.value.timerState.runnerState != TimerRunnerState.STOPPED
        }
    }
    val isTimerActive by remember {
        derivedStateOf {
            state.value.timerState.runnerState == TimerRunnerState.ACTIVE
        }
    }
    val timerMode by remember {
        derivedStateOf { state.value.timerMode }
    }
    var isTimerPressed by rememberSaveable { mutableStateOf(false) }
    val timerPreparationCoroutineScope = rememberCoroutineScope()

    val typingState = remember {
        derivedStateOf { state.value.typingState }
    }
    val isTypingEditing by remember {
        derivedStateOf { timerMode == TimerMode.TYPING && typingState.value.isInEditingMode }
    }
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)
    val imeAboveNavBarDp = with(density) { (imeBottomPx - navBarBottomPx).coerceAtLeast(0).toDp() }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    val resultsListState = rememberLazyListState()

    BoxWithConstraints(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .pointerInput(
                isTimerEnabled,
                isTimerActive,
                timerMode,
                typingState
            ) {
                if (!isTimerEnabled) return@pointerInput

                detectTapGestures(
                    onPress = { _ ->
                        if (isTimerActive || timerMode == TimerMode.TYPING) return@detectTapGestures

                        isTimerPressed = true
                        timerColor.value = preparationColor
                        val pressStartTime = System.currentTimeMillis()

                        val preparationJob = timerPreparationCoroutineScope.launch {
                            delay(500)
                            if (isTimerPressed) {
                                timerColor.value = readyTimerColor
                            }
                        }

                        try {
                            awaitRelease()

                            isTimerPressed = false
                            timerColor.value = defaultTimerColor
                            preparationJob.cancel()

                            val pressingDuration = System.currentTimeMillis() - pressStartTime
                            if (pressingDuration > 500) {
                                onTimerReset()
                                onTimerStart()
                            }
                        } catch (_: Exception) {
                            isTimerPressed = false
                            timerColor.value = defaultTimerColor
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
                                onToggleTypingEditingMode(!typingState.value.isInEditingMode)
                            }
                        }
                    },
                )
            }
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp)
    ) {
        LaunchedEffect(
            state.value.timerState.runnerState,
            state.value.typingState.isInEditingMode,
            state.value.typingState.inputTimeText,
            state.value.isWaitingForNewScramble,
            state.value.disconnectReason,
            timerMode
        ) {
            val shouldShowButtons = state.value.disconnectReason == null &&
                !state.value.isWaitingForNewScramble && when (timerMode) {
                TimerMode.TIMER -> state.value.timerState.runnerState == TimerRunnerState.STOPPED
                TimerMode.TYPING -> !typingState.value.isInEditingMode && typingState.value.inputTimeText.isNotBlank()
            }
            onToggleActionButtonsVisibility(shouldShowButtons)
        }

        val solveViewHeight = 64.dp
        val spaceBelowCenteredSolve = ((maxHeight - solveViewHeight) / 2).coerceAtLeast(0.dp)
        val keyboardOverlapShift = (imeAboveNavBarDp + 16.dp - spaceBelowCenteredSolve).coerceAtLeast(0.dp)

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

            AnimatedVisibility(
                visible = !isTimerActive,
                enter = visibilityEnterTransition,
                exit = visibilityExitTransition,
                modifier = Modifier
                    .constrainAs(topToolbar) {
                        top.linkTo(parent.top)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.fillToConstraints
                    }
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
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
                        enabled = state.value.disconnectReason == null && !isTimerActive && !typingState.value.isInEditingMode,
                        modifier = Modifier.height(48.dp)
                    )

                    val participants = remember {
                        derivedStateOf { state.value.connectedParticipants }
                    }
                    val currentSolveResults = remember {
                        derivedStateOf { state.value.currentSolve?.results }
                    }

                    CurrentSolveResults(
                        participants = participants.value,
                        results = currentSolveResults.value ?: emptyList(),
                        listState = resultsListState,
                        onShowResultsClick = { onShowResultsClick(true) },
                        modifier = Modifier
                            .height(48.dp)
                            .weight(1f)
                    )
                }
            }

            AnimatedVisibility(
                visible = !isTimerActive,
                enter = visibilityEnterTransition,
                exit = visibilityExitTransition,
                modifier = Modifier
                    .constrainAs(scrambleView) {
                        top.linkTo(topToolbar.bottom, margin = 8.dp)
                        bottom.linkTo(currentSolveView.top, margin = 8.dp)
                        start.linkTo(parent.start)
                        end.linkTo(parent.end)
                        width = Dimension.fillToConstraints
                        height = Dimension.fillToConstraints
                    }
            ) {
                ScrambleView(
                    scramble = state.value.currentSolve?.scramble,
                    waitingStatus = state.value.waitingStatus,
                    acknowledgedUsersCount = state.value.acknowledgedUsersCount,
                    requiredAckUsersCount = state.value.requiredAckUsersCount,
                    modifier = Modifier.fillMaxSize()
                )
            }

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
                        formattedTime = timerFormattedTime,
                        penalty = timerPenalty,
                        textColor = if (!state.value.isWaitingForNewScramble) timerColor.value else disabledTimerColor,
                        modifier = Modifier.fillMaxSize()
                    )

                    TimerMode.TYPING -> {
                        LaunchedEffect(typingState.value.isInEditingMode) {
                            keyboard?.let {
                                if (typingState.value.isInEditingMode) {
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
                            formattedTime = typingState.value.formattedTime,
                            rawInputTime = typingState.value.inputTimeText,
                            onTimeChange = {
                                val newText = it.filter { symbol -> symbol.isDigit() }
                                if (newText.length <= MAX_TIME_LENGTH) onTypingTimeTextChange(it)
                            },
                            isEditing = typingState.value.isInEditingMode,
                            onDone = {
                                onToggleTypingEditingMode(false)
                            },
                            penalty = typingState.value.penalty,
                            textColor = if (state.value.isWaitingForNewScramble || (!typingState.value.isInEditingMode && typingState.value.inputTimeText.isBlank())) {
                                disabledTimerColor
                            } else {
                                timerColor.value
                            },
                            focusManager = focusManager,
                            modifier = Modifier.focusRequester(focusRequester)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.value.isActionButtonsVisible,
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
                        TimerMode.TIMER -> state.value.timerState.penalty
                        TimerMode.TYPING -> typingState.value.penalty
                    },
                    onPenaltyChange = { penalty ->
                        onUpdatePenalty(penalty)
                    },
                    onSendResultClick = {
                        onSendResultClick()
                    }
                )
            }

            AnimatedVisibility(
                visible = !isTimerActive && !isTypingEditing,
                enter = visibilityEnterTransition,
                exit = visibilityExitTransition,
                modifier = Modifier.constrainAs(bottomToolbar) {
                    top.linkTo(currentSolveView.bottom)
                    bottom.linkTo(parent.bottom)
                    start.linkTo(parent.start)
                    end.linkTo(parent.end)
                    width = Dimension.fillToConstraints
                    verticalBias = 1f
                }
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    modifier = Modifier.height(IntrinsicSize.Min)
                ) {
                    InfoCard(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f)
                    ) {
                        val visibleSvg = if (state.value.isCurrentRoundReady) {
                            state.value.currentSolve?.scramble?.imageSvg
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
                        val localUser = LocalUser.current
                        val currentUserUid = state.value.currentUserUid.ifBlank { localUser?.uid.orEmpty() }

                        UserStatistics(
                            results = state.value.solves.flatMap { solve ->
                                solve.results.filter { result ->
                                    if (currentUserUid.isNotBlank() && result.userUid.isNotBlank()) {
                                        result.userUid == currentUserUid
                                    } else {
                                        result.userName == localUser?.username
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TimerSolveView(
    formattedTime: State<String>,
    penalty: State<PenaltyUi>,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onBackground,
    textStyle: TextStyle = MaterialTheme.typography.displayMedium
) {
    val textMeasurer = rememberTextMeasurer()

    Box(
        modifier = modifier
            .drawWithCache {
                val timeWithPenalty = when (penalty.value) {
                    PenaltyUi.DNF -> "DNF"
                    PenaltyUi.PLUS_TWO -> "${formattedTime.value}+"
                    PenaltyUi.NO_PENALTY -> formattedTime.value
                }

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
                                color = textColor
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
                        if (formattedTime.isNotBlank()) {
                            onDone()
                        }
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
    onShowResultsClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp)
) = LazyRow(
    state = listState,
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
        .clickable {
            onShowResultsClick()
        }
) {
    items(
        items = participants,
        key = { it.uid.ifBlank { it.username } }
    ) { participant ->
        val result = results.find { res ->
            if (participant.uid.isNotBlank() && res.userUid.isNotBlank()) {
                res.userUid == participant.uid
            } else {
                res.userName == participant.username
            }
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
                        .verticalScroll(scrollState)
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
    results: List<ResultUi>,
    modifier: Modifier = Modifier
) = Column(
    modifier = modifier.padding(8.dp)
) {
    val resultsInfo = results.map {
        ResultInfo(time = it.time, isDnf = it.penalty == PenaltyUi.DNF)
    }

    val statistic = StatisticManager.getStatistic(resultsInfo)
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
