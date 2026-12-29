package com.kerymov.ui_room.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kerymov.ui_common_speedcubing.models.PenaltyUi
import com.kerymov.ui_common_speedcubing.models.ResultUi
import com.kerymov.ui_common_speedcubing.models.ScrambleUi
import com.kerymov.ui_common_speedcubing.models.SolveUi
import com.kerymov.ui_core.components.Divider
import com.kerymov.ui_core.theme.RoomsTheme
import com.kerymov.ui_room.components.StatisticItem
import com.kerymov.ui_room.utils.RESULT_PLACEHOLDER
import com.kerymov.ui_room.utils.ResultInfo
import com.kerymov.ui_room.utils.StatisticManager
import com.kerymov.ui_room.utils.resultInWcaNotation
import com.kerymov.ui_room.utils.toWcaNotation
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomResultsBottomSheet(
    sheetState: SheetState,
    onDismissRequest: () -> Unit,
    participants: List<Pair<String, String>>,
    solves: List<SolveUi>,
    hasMoreHistory: Boolean = false,
    isLoadingHistory: Boolean = false,
    onLoadOlderSolves: () -> Unit = {},
    modifier: Modifier = Modifier,
) = ModalBottomSheet(
    sheetState = sheetState,
    onDismissRequest = onDismissRequest,
    dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.primary) },
    containerColor = MaterialTheme.colorScheme.background,
    modifier = modifier.statusBarsPadding()
) {
    Content(
        participants = participants,
        solves = solves,
        hasMoreHistory = hasMoreHistory,
        isLoadingHistory = isLoadingHistory,
        onLoadOlderSolves = onLoadOlderSolves,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun Content(
    participants: List<Pair<String, String>>,
    solves: List<SolveUi>,
    hasMoreHistory: Boolean = false,
    isLoadingHistory: Boolean = false,
    onLoadOlderSolves: () -> Unit = {},
    modifier: Modifier = Modifier
) = LazyTable(
    participants = participants,
    solves = solves,
    hasMoreHistory = hasMoreHistory,
    isLoadingHistory = isLoadingHistory,
    onLoadOlderSolves = onLoadOlderSolves,
    modifier = modifier
)

@Composable
fun LazyTable(
    participants: List<Pair<String, String>>,
    solves: List<SolveUi>,
    hasMoreHistory: Boolean = false,
    isLoadingHistory: Boolean = false,
    onLoadOlderSolves: () -> Unit = {},
    modifier: Modifier = Modifier
) = Column(modifier = modifier) {
    val leadingColumnModifier = Modifier
        .padding(horizontal = 4.dp)
        .width(48.dp)
    val defaultColumnModifier = Modifier
        .padding(horizontal = 4.dp)
        .width(96.dp)

    val (reversedSolves, tableData, resultsByParticipant) = remember(solves, participants) {
        val ascendingSolves = solves.sortedBy { it.solveNumber }
        val descendingSolves = ascendingSolves.asReversed()
        val computedTableData = descendingSolves.map { solve ->
            val byUid = HashMap<String, ResultUi>(solve.results.size)
            val byName = HashMap<String, ResultUi>(solve.results.size)
            val legacyByName = HashMap<String, ResultUi>()
            solve.results.forEach { result ->
                if (result.userUid.isNotBlank()) {
                    byUid[result.userUid] = result
                } else if (result.userName.isNotBlank()) {
                    legacyByName[result.userName] = result
                }
                if (result.userName.isNotBlank()) {
                    byName[result.userName] = result
                }
            }
            participants.map { (uid, username) ->
                if (uid.isNotBlank()) {
                    byUid[uid] ?: legacyByName[username]
                } else {
                    byName[username]
                }
            }
        }
        val groupedResults = HashMap<String, List<ResultUi>>(participants.size)
        participants.forEach { (uid, username) ->
            val key = uid.ifBlank { username }
            groupedResults[key] = ascendingSolves.flatMap { solve ->
                solve.results.filter { result ->
                    if (uid.isNotBlank() && result.userUid.isNotBlank()) {
                        result.userUid == uid
                    } else {
                        result.userName == username
                    }
                }
            }
        }
        Triple(descendingSolves, computedTableData, groupedResults)
    }

    val horizontalScrollState = rememberScrollState()

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(
            items = participants,
            key = { (uid, username) -> uid.ifBlank { username } }
        ) { (uid, username) ->
            val key = uid.ifBlank { username }
            val userResults = resultsByParticipant[key].orEmpty()
            UserStatistics(username = username, results = userResults)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .background(color = MaterialTheme.colorScheme.primary)
            .padding(vertical = 8.dp)
            .horizontalScroll(horizontalScrollState)
    ) {
        TableCellItem(
            text = "#",
            color = MaterialTheme.colorScheme.onPrimary,
            textStyle = MaterialTheme.typography.titleSmall,
            modifier = leadingColumnModifier
        )

        participants.forEach { (_, username) ->
            TableCellItem(
                text = username,
                color = MaterialTheme.colorScheme.onPrimary,
                textStyle = MaterialTheme.typography.titleSmall,
                modifier = defaultColumnModifier
            )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .horizontalScroll(horizontalScrollState)
    ) {
        itemsIndexed(
            items = reversedSolves,
            key = { _, solve -> solve.solveNumber }
        ) { index, solve ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillParentMaxWidth()
            ) {
                TableCellItem(
                    text = solve.solveNumber.toString(),
                    color = MaterialTheme.colorScheme.outlineVariant,
                    textStyle = MaterialTheme.typography.titleSmall,
                    modifier = leadingColumnModifier
                )

                tableData[index].forEach { rawResult ->
                    val time = rawResult?.time
                    val penalty = rawResult?.penalty

                    val result = time?.let {
                        resultInWcaNotation(it, penalty ?: PenaltyUi.NO_PENALTY)
                    } ?: RESULT_PLACEHOLDER

                    ResultItem(
                        text = result,
                        modifier = defaultColumnModifier
                    )
                }
            }
        }

        if (hasMoreHistory) {
            item(key = "load_older_solves") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillParentMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    if (isLoadingHistory) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(24.dp)
                        )
                    } else {
                        TextButton(onClick = onLoadOlderSolves) {
                            Text(text = "Load older solves")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableCellItem(
    text: String,
    color: Color = MaterialTheme.colorScheme.onBackground,
    textStyle: TextStyle = MaterialTheme.typography.titleMedium,
    modifier: Modifier = Modifier
) = Text(
    text = text,
    style = textStyle,
    color = color,
    textAlign = TextAlign.Center,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)
)

@Composable
private fun ResultItem(text: String, modifier: Modifier) = Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    textAlign = TextAlign.Center,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
    modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp)
)

@Composable
private fun UserStatistics(
    username: String,
    results: List<ResultUi>
) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
        .clip(RoundedCornerShape(16.dp))
        .border(
            width = 1.dp,
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(16.dp)
        )
        .width(156.dp)
) {
    Column(
        modifier = Modifier
            .padding(8.dp)
            .fillMaxWidth()
    ) {
        val statistic = remember(results) {
            val resultsInfo = results.map {
                ResultInfo(time = it.time, isDnf = it.penalty == PenaltyUi.DNF)
            }
            StatisticManager.getStatistic(resultsInfo)
        }
        val defaultRowModifier = Modifier.weight(1f)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            StatisticItem(label = "best", value = statistic.bestTime.toWcaNotation(), modifier = defaultRowModifier)
            Spacer(Modifier.width(2.dp))
            StatisticItem(label = "worst", value = statistic.worstTime.toWcaNotation(), modifier = defaultRowModifier)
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
            StatisticItem(label = "ao5", value = statistic.averageOfFive.toWcaNotation(), modifier = defaultRowModifier)
            Spacer(Modifier.width(2.dp))
            StatisticItem(label = "ao12", value = statistic.averageOfTwelve.toWcaNotation(), modifier = defaultRowModifier)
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
            StatisticItem(label = "ao100", value = statistic.averageOfHundred.toWcaNotation(), modifier = defaultRowModifier)
            Spacer(Modifier.width(2.dp))
            StatisticItem(label = "mean", value = statistic.mean.toWcaNotation(), modifier = defaultRowModifier)
        }
    }

    Text(
        text = username,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleSmall,
        color = contentColorFor(MaterialTheme.colorScheme.primary),
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.primary)
            .padding(vertical = 8.dp, horizontal = 12.dp)
    )
}

@Preview(showBackground = true)
@Composable
private fun RoomResultsSheetContentPreview() {
    val participants = listOf(
        "uid1" to "User1",
        "uid2" to "User2",
        "uid3" to "User3",
        "uid4" to "Username",
        "uid5" to "Long Username"
    )
    val solves = List(20) { index ->
        SolveUi(
            solveNumber = index + 1,
            scramble = ScrambleUi("", null),
            results = listOf(
                ResultUi("uid1", "User1", Random.nextLong(0, 15000), PenaltyUi.NO_PENALTY),
                ResultUi("uid2", "User2", Random.nextLong(15000, 60000), PenaltyUi.NO_PENALTY),
                ResultUi("uid3", "User3", Random.nextLong(15000, 100000), PenaltyUi.PLUS_TWO),
                ResultUi("uid4", "Username", Random.nextLong(0, 100000), PenaltyUi.DNF),
                ResultUi("uid5", "Long Username", Random.nextLong(70000, 100000), PenaltyUi.NO_PENALTY)
            )
        )
    }

    RoomsTheme {
        Content(
            participants = participants,
            solves = solves,
            modifier = Modifier.fillMaxSize()
        )
    }
}
