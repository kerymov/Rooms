package com.kerymov.data_room.models.mappers

import com.kerymov.data_room.models.ConnectedUserFirestoreDto
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.SolveResultFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Event
import com.kerymov.domain_common_speedcubing.models.Penalty
import com.kerymov.domain_common_speedcubing.models.Result
import com.kerymov.domain_common_speedcubing.models.Scramble
import com.kerymov.domain_common_speedcubing.models.Solve
import com.kerymov.domain_room.models.RoomParticipant
import com.kerymov.domain_room.models.RoomSession

const val STALE_USER_THRESHOLD_MS = 150_000L

fun ConnectedUserFirestoreDto.isValidParticipant(mapKeyUid: String = uid): Boolean {
    val effectiveUid = uid.ifBlank { mapKeyUid }
    return effectiveUid.isNotBlank() && username.isNotBlank()
}

fun ConnectedUserFirestoreDto.isActive(
    nowMillis: Long,
    staleThresholdMs: Long = STALE_USER_THRESHOLD_MS,
    mapKeyUid: String = uid
): Boolean {
    if (!isValidParticipant(mapKeyUid)) return false
    val lastHeartbeatMillis = this.lastHeartbeatAt?.toDate()?.time ?: return true
    return (nowMillis - lastHeartbeatMillis) <= staleThresholdMs
}

fun LiveRoomFirestoreDto.activeUsers(
    nowMillis: Long = System.currentTimeMillis(),
    staleThresholdMs: Long = STALE_USER_THRESHOLD_MS
): Map<String, ConnectedUserFirestoreDto> {
    return connectedUsers.mapNotNull { (key, user) ->
        if (key.isNotBlank() && user.isActive(nowMillis, staleThresholdMs, mapKeyUid = key)) {
            key to user.copy(uid = user.uid.ifBlank { key })
        } else {
            null
        }
    }.toMap()
}

fun LiveRoomFirestoreDto.isAdminStaleOrAbsent(
    nowMillis: Long = System.currentTimeMillis(),
    staleThresholdMs: Long = STALE_USER_THRESHOLD_MS
): Boolean {
    if (administratorUid.isBlank()) return true
    val adminPresence = connectedUsers[administratorUid] ?: return true
    return !adminPresence.isActive(nowMillis, staleThresholdMs, mapKeyUid = administratorUid)
}

fun SolveResultFirestoreDto.toDomainResult(): Result {
    val parsedPenalty = Penalty.entries.find { it.name == this.penalty } ?: Penalty.NO_PENALTY
    return Result(
        userUid = this.userUid,
        userName = this.userName,
        time = this.timeInMilliseconds,
        penalty = parsedPenalty
    )
}

fun SolveFirestoreDto.toDomainSolve(imageSvg: String? = null): Solve {
    return Solve(
        solveNumber = this.solveNumber,
        scramble = Scramble(
            scramble = this.scramble,
            imageSvg = imageSvg
        ),
        results = this.results.values
            .sortedBy { it.submittedAt?.toDate()?.time ?: Long.MAX_VALUE }
            .map { it.toDomainResult() }
    )
}

fun LiveRoomFirestoreDto.toDomainRoomSession(
    currentSolveDto: SolveFirestoreDto?,
    currentSolveSvg: String?,
    currentUserUid: String,
    nowMillis: Long = System.currentTimeMillis(),
    staleThresholdMs: Long = STALE_USER_THRESHOLD_MS
): RoomSession {
    val activeMap = activeUsers(nowMillis, staleThresholdMs)
    val activeUids = activeMap.keys
    val hasStaleUsers = activeMap.size < connectedUsers.size
    val adminStaleOrAbsent = isAdminStaleOrAbsent(nowMillis, staleThresholdMs)

    val participants = activeMap.entries
        .sortedWith(
            compareBy<Map.Entry<String, ConnectedUserFirestoreDto>>(
                { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE },
                { it.key }
            )
        )
        .map { (uid, user) ->
            RoomParticipant(
                uid = uid,
                username = user.username.trim(),
                isAdmin = uid == administratorUid,
                joinedAtMillis = user.joinedAt?.toDate()?.time ?: 0L
            )
        }

    val effectiveCurrentSolveDto = currentSolveDto?.takeIf { it.solveNumber == currentSolveNumber }
    val currentSolve = effectiveCurrentSolveDto?.toDomainSolve(imageSvg = currentSolveSvg)

    val requiredActiveAckUids = effectiveCurrentSolveDto?.requiredAckUids
        ?.filter { it in activeUids }
        .orEmpty()
        .toSet()

    val acknowledgedUids = effectiveCurrentSolveDto?.acknowledgedBy
        ?.filterValues { it }
        ?.keys
        .orEmpty()

    val acknowledgedRequiredCount = requiredActiveAckUids.count { it in acknowledgedUids }

    val isCurrentRoundReady = effectiveCurrentSolveDto != null && (
        requiredActiveAckUids.isEmpty() ||
            requiredActiveAckUids.all { it in acknowledgedUids }
    )

    val hasCurrentUserAcknowledged = effectiveCurrentSolveDto != null &&
        (currentUserUid in acknowledgedUids)

    val isCurrentUserRequiredToAck = effectiveCurrentSolveDto != null &&
        (currentUserUid in requiredActiveAckUids)

    val areAllConnectedUsersFinishedCurrentSolve = effectiveCurrentSolveDto != null &&
        activeUids.isNotEmpty() &&
        activeUids.all { uid -> effectiveCurrentSolveDto.results.containsKey(uid) }

    val mergedParticipantNames = buildMap {
        participantNames.forEach { (uid, name) ->
            if (uid.isNotBlank() && name.isNotBlank()) put(uid, name.trim())
        }
        activeMap.forEach { (uid, user) ->
            if (uid.isNotBlank() && user.username.isNotBlank()) put(uid, user.username.trim())
        }
        effectiveCurrentSolveDto?.results?.forEach { (uid, result) ->
            val effectiveUid = result.userUid.ifBlank { uid }
            if (effectiveUid.isNotBlank() && result.userName.isNotBlank()) {
                put(effectiveUid, result.userName.trim())
            }
        }
    }

    return RoomSession(
        roomId = id,
        roomName = name,
        event = parseEvent(settings.event),
        administratorUid = administratorUid,
        administratorName = administratorName.orEmpty(),
        currentSolveNumber = currentSolveNumber,
        currentSolve = currentSolve,
        isCurrentRoundReady = isCurrentRoundReady,
        acknowledgedUsersCount = acknowledgedRequiredCount,
        requiredAckUsersCount = requiredActiveAckUids.size,
        hasCurrentUserAcknowledged = hasCurrentUserAcknowledged,
        isCurrentUserRequiredToAck = isCurrentUserRequiredToAck,
        areAllConnectedUsersFinishedCurrentSolve = areAllConnectedUsersFinishedCurrentSolve,
        hasStaleUsers = hasStaleUsers,
        isAdminStaleOrAbsent = adminStaleOrAbsent,
        connectedUsers = participants,
        allParticipantNames = mergedParticipantNames,
        usersLimit = settings.usersLimit
    )
}

fun parseEvent(rawEvent: String): Event {
    return Event.entries.find { it.name == rawEvent } ?: Event.THREE_BY_THREE
}
