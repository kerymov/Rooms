package com.kerymov.data_room.dataSources

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.kerymov.data_core.firestore.FirestoreSnapshot
import com.kerymov.data_core.firestore.getFromServer
import com.kerymov.data_core.firestore.observeSnapshot
import com.kerymov.data_room.models.ConnectedUserFirestoreDto
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.UserSessionFirestoreDto
import com.kerymov.data_room.models.mappers.STALE_USER_THRESHOLD_MS
import com.kerymov.data_room.models.mappers.activeUsers
import com.kerymov.data_room.models.mappers.isAdminStaleOrAbsent
import com.kerymov.data_room.models.mappers.isValidParticipant
import com.kerymov.domain_common_speedcubing.models.Penalty
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class RoomNotFoundDataException : Exception("Room not found")
class RoomFullDataException : Exception("Room is full")
class NotRoomAdminDataException : Exception("Only the room administrator can perform this action")
class UserNotInRoomDataException : Exception("User is not connected to this room")
class RoundAlreadyAdvancedDataException : Exception("Round has already advanced")

class RemoteRoomDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private fun roomDoc(roomId: String) = firestore.collection(ROOMS_COLLECTION).document(roomId)

    private fun solvesCollection(roomId: String) = roomDoc(roomId).collection(SOLVES_SUBCOLLECTION)

    private fun solveDoc(roomId: String, solveNumber: Int) =
        solvesCollection(roomId).document(solveNumber.toString())

    private fun userSessionDoc(uid: String) =
        firestore.collection(USER_SESSIONS_COLLECTION).document(uid)

    private fun roomNameDoc(normalizedNameHash: String) =
        firestore.collection(ROOM_NAMES_COLLECTION).document(normalizedNameHash)

    fun observeRoom(roomId: String): Flow<FirestoreSnapshot<LiveRoomFirestoreDto?>> {
        // Exposes MetadataChanges.INCLUDE snapshots (including isFromCache / hasPendingWrites).
        // RoomRepositoryImpl strictly guards disconnect/deletion evaluation on !isFromCache so
        // stale local cache from server transactions can never trigger false disconnects.
        return roomDoc(roomId).observeSnapshot { snapshot ->
            if (!snapshot.exists()) {
                null
            } else {
                snapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = snapshot.id)
            }
        }.distinctUntilChanged()
    }

    fun observeCurrentSolve(roomId: String, solveNumber: Int): Flow<FirestoreSnapshot<SolveFirestoreDto?>> {
        return solveDoc(roomId, solveNumber).observeSnapshot { snapshot ->
            if (!snapshot.exists()) {
                null
            } else {
                snapshot.toObject(SolveFirestoreDto::class.java)
            }
        }.distinctUntilChanged()
    }

    fun observeUserSession(uid: String): Flow<FirestoreSnapshot<UserSessionFirestoreDto?>> {
        // Exposes MetadataChanges.INCLUDE snapshots; RoomRepositoryImpl ignores cached
        // activeRoomId values when evaluating CONNECTED_ELSEWHERE.
        return userSessionDoc(uid).observeSnapshot { snapshot ->
            if (!snapshot.exists()) {
                null
            } else {
                snapshot.toObject(UserSessionFirestoreDto::class.java)
            }
        }.distinctUntilChanged()
    }

    suspend fun probeRoomSessionFromServer(roomId: String, uid: String) = coroutineScope {
        val roomProbe = async { roomDoc(roomId).getFromServer { Unit } }
        val sessionProbe = async { userSessionDoc(uid).getFromServer { Unit } }
        roomProbe.await()
        sessionProbe.await()
    }

    suspend fun fetchSolvesHistory(
        roomId: String,
        beforeSolveNumber: Int? = null,
        limit: Int = 100
    ): List<SolveFirestoreDto> {
        var query: Query = solvesCollection(roomId)
            .orderBy(FIELD_SOLVE_NUMBER, Query.Direction.DESCENDING)

        if (beforeSolveNumber != null) {
            query = query.whereLessThan(FIELD_SOLVE_NUMBER, beforeSolveNumber)
        }

        val snapshot = query.limit(limit.toLong()).get().await()
        return snapshot.documents
            .mapNotNull { it.toObject(SolveFirestoreDto::class.java) }
            .sortedBy { it.solveNumber }
    }

    suspend fun getActiveRoomId(uid: String): String? {
        val snapshot = userSessionDoc(uid).get(Source.SERVER).await()
        if (!snapshot.exists()) return null
        return snapshot.toObject(UserSessionFirestoreDto::class.java)?.activeRoomId
    }

    suspend fun joinRoom(
        roomId: String,
        uid: String,
        username: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        var attemptedSpeculativeTakeover = false
        try {
            joinRoomInternal(
                roomId = roomId,
                uid = uid,
                username = username,
                nowMillis = nowMillis,
                forceStandardNonAdminJoin = false,
                onSpeculativeTakeoverAttempt = { attempted -> attemptedSpeculativeTakeover = attempted }
            )
        } catch (e: FirebaseFirestoreException) {
            if (attemptedSpeculativeTakeover && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                // Fallback to standard non-admin join (Rule #3) if client clock skew caused
                // a speculative stale-admin takeover (Rule #4) to be rejected by server time.
                joinRoomInternal(
                    roomId = roomId,
                    uid = uid,
                    username = username,
                    nowMillis = nowMillis,
                    forceStandardNonAdminJoin = true
                )
            } else {
                throw e
            }
        }
    }

    private suspend fun joinRoomInternal(
        roomId: String,
        uid: String,
        username: String,
        nowMillis: Long,
        forceStandardNonAdminJoin: Boolean,
        onSpeculativeTakeoverAttempt: (Boolean) -> Unit = {}
    ) {
        val safeUsername = username.trim().ifBlank { "Player" }

        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val sessionRef = userSessionDoc(uid)

            val sessionSnapshot = transaction.get(sessionRef)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val writeStaleThresholdMs = CLIENT_WRITE_STALE_THRESHOLD_MS
            val activeMap = room.activeUsers(nowMillis, writeStaleThresholdMs)
            val alreadyConnected = room.connectedUsers.containsKey(uid)
            val isAdmin = room.administratorUid == uid
            val adminStaleOrAbsent = room.isAdminStaleOrAbsent(nowMillis, writeStaleThresholdMs)
            val canMutateRoomWide = isAdmin || (!forceStandardNonAdminJoin && adminStaleOrAbsent)
            onSpeculativeTakeoverAttempt(!isAdmin && canMutateRoomWide)

            if (!alreadyConnected && activeMap.size >= room.settings.usersLimit) {
                throw RoomFullDataException()
            }

            // Read previous room BEFORE any writes so room switching is fully atomic
            val previousRoomId = if (sessionSnapshot.exists()) {
                sessionSnapshot.getString(FIELD_ACTIVE_ROOM_ID)?.takeIf { it.isNotBlank() && it != roomId }
            } else {
                null
            }
            val previousRoomRef = previousRoomId?.let { roomDoc(it) }
            val previousRoomSnapshot = previousRoomRef?.let { transaction.get(it) }
            val previousRoomUpdates = if (previousRoomSnapshot != null && previousRoomSnapshot.exists()) {
                val previousRoom = previousRoomSnapshot
                    .toObject(LiveRoomFirestoreDto::class.java)
                    ?.copy(id = previousRoomSnapshot.id)
                if (previousRoom != null && previousRoom.connectedUsers.containsKey(uid)) {
                    buildLeaveRoomUpdates(previousRoom, uid, nowMillis)
                } else {
                    null
                }
            } else {
                null
            }

            val selfEntry = mapOf(
                FIELD_UID to uid,
                FIELD_USERNAME to safeUsername,
                FIELD_JOINED_AT to (room.connectedUsers[uid]?.joinedAt ?: FieldValue.serverTimestamp()),
                FIELD_LAST_HEARTBEAT_AT to FieldValue.serverTimestamp()
            )

            val roomUpdates = mutableMapOf<String, Any>()

            if (canMutateRoomWide) {
                // Admin or empty/stale-admin takeover: allowed by scoped security rules to prune stale/malformed users & set admin
                val nextConnectedUsers = mutableMapOf<String, Any>()
                activeMap.forEach { (memberUid, member) ->
                    if (memberUid != uid) {
                        nextConnectedUsers[memberUid] = member.toFirestoreMap(memberUid)
                    }
                }
                nextConnectedUsers[uid] = selfEntry

                val nextNames = buildList {
                    activeMap.entries
                        .filter { it.key != uid }
                        .sortedBy { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .forEach { add(it.value.username.trim()) }
                    add(safeUsername)
                }

                roomUpdates[FIELD_CONNECTED_USERS] = nextConnectedUsers
                roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextConnectedUsers.size
                roomUpdates["$FIELD_PARTICIPANT_NAMES.$uid"] = safeUsername

                if (room.kickedAt.containsKey(uid)) {
                    roomUpdates["$FIELD_KICKED_AT.$uid"] = FieldValue.delete()
                }

                // Rule #6: if only one user or admin absent/stale, joining user becomes admin
                if (nextConnectedUsers.size == 1 || adminStaleOrAbsent) {
                    roomUpdates[FIELD_ADMINISTRATOR_UID] = uid
                    roomUpdates[FIELD_ADMINISTRATOR_NAME] = safeUsername
                }
            } else {
                // Standard non-admin join: strictly mutates only own keys + synced names/count
                val nextNames = buildList {
                    room.connectedUsers.entries
                        .filter { it.key != uid && it.value.isValidParticipant(it.key) }
                        .sortedBy { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .forEach { add(it.value.username.trim()) }
                    add(safeUsername)
                }
                val nextCount = if (alreadyConnected) room.connectedUsers.size else room.connectedUsers.size + 1

                roomUpdates["$FIELD_CONNECTED_USERS.$uid"] = selfEntry
                roomUpdates["$FIELD_PARTICIPANT_NAMES.$uid"] = safeUsername
                roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextCount

                if (room.kickedAt.containsKey(uid)) {
                    roomUpdates["$FIELD_KICKED_AT.$uid"] = FieldValue.delete()
                }
            }

            if (previousRoomRef != null && previousRoomUpdates != null) {
                transaction.update(previousRoomRef, previousRoomUpdates)
            }
            transaction.update(roomRef, roomUpdates)
            transaction.set(
                sessionRef,
                mapOf(
                    FIELD_UID to uid,
                    FIELD_ACTIVE_ROOM_ID to roomId,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                )
            )
            Unit
        }.await()
    }

    suspend fun leaveRoom(
        roomId: String,
        uid: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val sessionRef = userSessionDoc(uid)

            val roomSnapshot = transaction.get(roomRef)
            val sessionSnapshot = transaction.get(sessionRef)

            if (roomSnapshot.exists()) {
                val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                if (room != null && room.connectedUsers.containsKey(uid)) {
                    transaction.update(roomRef, buildLeaveRoomUpdates(room, uid, nowMillis))
                }
            }

            if (sessionSnapshot.exists()) {
                val currentActive = sessionSnapshot.getString(FIELD_ACTIVE_ROOM_ID)
                if (currentActive == roomId) {
                    transaction.update(
                        sessionRef,
                        mapOf(
                            FIELD_ACTIVE_ROOM_ID to null,
                            FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            Unit
        }.await()
    }

    suspend fun sendHeartbeat(roomId: String, uid: String) {
        // Run inside a transaction so a heartbeat NEVER resurrects a partial/nameless ghost entry
        // after the user was auto-disconnected, kicked, or pruned from connectedUsers.
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val existing = room.connectedUsers[uid]
            if (existing == null || !existing.isValidParticipant(uid)) {
                throw UserNotInRoomDataException()
            }

            transaction.update(
                roomRef,
                "$FIELD_CONNECTED_USERS.$uid.$FIELD_LAST_HEARTBEAT_AT",
                FieldValue.serverTimestamp()
            )
            Unit
        }.await()
    }

    suspend fun pruneStaleUsers(
        roomId: String,
        callerUid: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) return@runTransaction

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: return@runTransaction

            val activeMap = room.activeUsers(nowMillis, CLIENT_WRITE_STALE_THRESHOLD_MS)
            val hasStaleUsers = activeMap.size < room.connectedUsers.size
            val adminStaleOrAbsent = room.isAdminStaleOrAbsent(nowMillis, CLIENT_WRITE_STALE_THRESHOLD_MS)

            if (!hasStaleUsers && !adminStaleOrAbsent) return@runTransaction

            // Only admin (when active) or fallback caller (when admin is stale/absent) may prune
            val isAuthorized = room.administratorUid == callerUid || adminStaleOrAbsent
            if (!isAuthorized) return@runTransaction

            val nextConnectedUsers = activeMap.mapValues { (memberUid, user) ->
                user.toFirestoreMap(memberUid)
            }
            val nextNames = activeMap.values
                .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.username.trim() }

            val roomUpdates = mutableMapOf<String, Any>(
                FIELD_CONNECTED_USERS to nextConnectedUsers,
                FIELD_CONNECTED_USER_NAMES to nextNames,
                FIELD_CONNECTED_USERS_COUNT to nextConnectedUsers.size
            )

            if (activeMap.size == 1) {
                val (soleUid, soleUser) = activeMap.entries.first()
                roomUpdates[FIELD_ADMINISTRATOR_UID] = soleUid
                roomUpdates[FIELD_ADMINISTRATOR_NAME] = soleUser.username.trim()
            } else if (activeMap.isNotEmpty() && !activeMap.containsKey(room.administratorUid)) {
                val (nextAdminUid, nextAdmin) = activeMap.entries.random()
                roomUpdates[FIELD_ADMINISTRATOR_UID] = nextAdminUid
                roomUpdates[FIELD_ADMINISTRATOR_NAME] = nextAdmin.username.trim()
            }

            transaction.update(roomRef, roomUpdates)
        }.await()
    }

    suspend fun submitSolveResult(
        roomId: String,
        solveNumber: Int,
        uid: String,
        username: String,
        timeInMilliseconds: Long,
        penalty: Penalty
    ) {
        val safeUsername = username.trim().ifBlank { "Player" }

        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val currentSolveRef = solveDoc(roomId, solveNumber)

            val roomSnapshot = transaction.get(roomRef)
            val solveSnapshot = transaction.get(currentSolveRef)

            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val existing = room.connectedUsers[uid]
            if (existing == null || !existing.isValidParticipant(uid)) {
                throw UserNotInRoomDataException()
            }

            if (room.currentSolveNumber != solveNumber || !solveSnapshot.exists()) {
                throw RoundAlreadyAdvancedDataException()
            }

            val existingSolve = solveSnapshot.toObject(SolveFirestoreDto::class.java)
            if (existingSolve?.results?.containsKey(uid) == true) {
                return@runTransaction
            }

            val resultMap = mapOf(
                FIELD_USER_UID to uid,
                FIELD_USER_NAME to safeUsername,
                FIELD_TIME_IN_MILLIS to timeInMilliseconds,
                FIELD_PENALTY to penalty.name,
                FIELD_SUBMITTED_AT to FieldValue.serverTimestamp()
            )

            // Scoped update touching ONLY solves/{solveNumber}.results.<uid>
            transaction.update(currentSolveRef, "$FIELD_RESULTS.$uid", resultMap)
            Unit
        }.await()
    }

    suspend fun publishNextRound(
        roomId: String,
        adminUid: String,
        expectedCurrentSolveNumber: Int,
        scramble: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val adminEntry = room.connectedUsers[adminUid]
            if (adminEntry == null || !adminEntry.isValidParticipant(adminUid)) {
                throw UserNotInRoomDataException()
            }

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            if (room.currentSolveNumber != expectedCurrentSolveNumber) {
                return@runTransaction
            }

            val nextSolveNumber = expectedCurrentSolveNumber + 1
            val activeUids = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS).keys.toList()
            val nextSolveRef = solveDoc(roomId, nextSolveNumber)

            val newSolveMap = mapOf(
                FIELD_SOLVE_NUMBER to nextSolveNumber,
                FIELD_SCRAMBLE to scramble,
                FIELD_REQUIRED_ACK_UIDS to activeUids,
                FIELD_ACKNOWLEDGED_BY to mapOf(adminUid to true),
                FIELD_RESULTS to emptyMap<String, Any>(),
                FIELD_CREATED_AT to FieldValue.serverTimestamp()
            )

            transaction.set(nextSolveRef, newSolveMap)
            transaction.update(roomRef, FIELD_CURRENT_SOLVE_NUMBER, nextSolveNumber)
        }.await()
    }

    suspend fun acknowledgeScramble(
        roomId: String,
        solveNumber: Int,
        uid: String
    ) {
        solveDoc(roomId, solveNumber)
            .update("$FIELD_ACKNOWLEDGED_BY.$uid", true)
            .await()
    }

    suspend fun forceNewRound(
        roomId: String,
        adminUid: String,
        scramble: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val adminEntry = room.connectedUsers[adminUid]
            if (adminEntry == null || !adminEntry.isValidParticipant(adminUid)) {
                throw UserNotInRoomDataException()
            }

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            val nextSolveNumber = room.currentSolveNumber + 1
            val activeUids = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS).keys.toList()
            val nextSolveRef = solveDoc(roomId, nextSolveNumber)

            val newSolveMap = mapOf(
                FIELD_SOLVE_NUMBER to nextSolveNumber,
                FIELD_SCRAMBLE to scramble,
                FIELD_REQUIRED_ACK_UIDS to activeUids,
                FIELD_ACKNOWLEDGED_BY to mapOf(adminUid to true),
                FIELD_RESULTS to emptyMap<String, Any>(),
                FIELD_CREATED_AT to FieldValue.serverTimestamp()
            )

            transaction.set(nextSolveRef, newSolveMap)
            transaction.update(roomRef, FIELD_CURRENT_SOLVE_NUMBER, nextSolveNumber)
        }.await()
    }

    suspend fun removeUser(
        roomId: String,
        adminUid: String,
        targetUid: String
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)

            val roomSnapshot = transaction.get(roomRef)

            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            if (room.administratorUid != adminUid || targetUid == adminUid) {
                throw NotRoomAdminDataException()
            }

            if (!room.connectedUsers.containsKey(targetUid)) {
                throw UserNotInRoomDataException()
            }

            val remaining = room.connectedUsers.filterKeys { it != targetUid }
            val nextNames = remaining.entries
                .filter { it.value.isValidParticipant(it.key) }
                .sortedBy { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.value.username.trim() }

            val roomUpdates = mapOf<String, Any>(
                "$FIELD_CONNECTED_USERS.$targetUid" to FieldValue.delete(),
                FIELD_CONNECTED_USER_NAMES to nextNames,
                FIELD_CONNECTED_USERS_COUNT to remaining.size,
                "$FIELD_KICKED_AT.$targetUid" to FieldValue.serverTimestamp()
            )

            transaction.update(roomRef, roomUpdates)
            Unit
        }.await()
    }

    suspend fun transferAdminRights(
        roomId: String,
        adminUid: String,
        targetUid: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val callerEntry = room.connectedUsers[adminUid]
            if (callerEntry == null || !callerEntry.isValidParticipant(adminUid)) {
                throw UserNotInRoomDataException()
            }

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            val activeMap = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS)
            val targetUser = activeMap[targetUid] ?: throw UserNotInRoomDataException()

            transaction.update(
                roomRef,
                mapOf(
                    FIELD_ADMINISTRATOR_UID to targetUid,
                    FIELD_ADMINISTRATOR_NAME to targetUser.username.trim()
                )
            )
            Unit
        }.await()
    }

    suspend fun deleteRoom(
        roomId: String,
        adminUid: String
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val sessionRef = userSessionDoc(adminUid)

            val roomSnapshot = transaction.get(roomRef)
            val sessionSnapshot = transaction.get(sessionRef)

            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val callerEntry = room.connectedUsers[adminUid]
            if (callerEntry == null || !callerEntry.isValidParticipant(adminUid)) {
                throw UserNotInRoomDataException()
            }

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            val nameRef = room.normalizedNameHash
                .takeIf { it.isNotBlank() }
                ?.let { roomNameDoc(it) }
            val nameSnapshot = nameRef?.let { transaction.get(it) }

            transaction.delete(roomRef)
            if (nameRef != null && nameSnapshot?.exists() == true) {
                val reservedRoomId = nameSnapshot.getString(FIELD_ROOM_ID)
                if (reservedRoomId == null || reservedRoomId == roomId) {
                    transaction.delete(nameRef)
                }
            }
            if (sessionSnapshot.exists() && sessionSnapshot.getString(FIELD_ACTIVE_ROOM_ID) == roomId) {
                transaction.update(
                    sessionRef,
                    mapOf(
                        FIELD_ACTIVE_ROOM_ID to null,
                        FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                    )
                )
            }
            Unit
        }.await()
    }

    private fun buildLeaveRoomUpdates(
        room: LiveRoomFirestoreDto,
        uid: String,
        nowMillis: Long
    ): Map<String, Any> {
        val isAdmin = room.administratorUid == uid
        val roomUpdates = mutableMapOf<String, Any>()

        if (isAdmin) {
            val remainingActive = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS)
                .filterKeys { it != uid }

            val nextConnectedUsers = remainingActive.mapValues { (memberUid, user) ->
                user.toFirestoreMap(memberUid)
            }
            val nextNames = remainingActive.values
                .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.username.trim() }

            roomUpdates[FIELD_CONNECTED_USERS] = nextConnectedUsers
            roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
            roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextConnectedUsers.size

            // Rule #6 & #7: transfer admin randomly to another valid active participant (sole user if 1)
            if (remainingActive.isNotEmpty()) {
                val (nextAdminUid, nextAdmin) = remainingActive.entries.random()
                roomUpdates[FIELD_ADMINISTRATOR_UID] = nextAdminUid
                roomUpdates[FIELD_ADMINISTRATOR_NAME] = nextAdmin.username.trim()
            }
        } else {
            // Non-admin leave: strictly mutate only own connectedUsers.<uid> + synced counts/names
            val remaining = room.connectedUsers.filterKeys { it != uid }
            val nextNames = remaining.entries
                .filter { it.value.isValidParticipant(it.key) }
                .sortedBy { it.value.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.value.username.trim() }

            roomUpdates["$FIELD_CONNECTED_USERS.$uid"] = FieldValue.delete()
            roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
            roomUpdates[FIELD_CONNECTED_USERS_COUNT] = remaining.size
        }

        return roomUpdates
    }

    private fun ConnectedUserFirestoreDto.toFirestoreMap(authoritativeUid: String): Map<String, Any?> {
        return mapOf(
            FIELD_UID to authoritativeUid,
            FIELD_USERNAME to username.trim(),
            FIELD_JOINED_AT to joinedAt,
            FIELD_LAST_HEARTBEAT_AT to lastHeartbeatAt
        )
    }

    internal companion object {
        const val CLIENT_STALE_TAKEOVER_BUFFER_MS = 15_000L
        const val CLIENT_WRITE_STALE_THRESHOLD_MS = STALE_USER_THRESHOLD_MS + CLIENT_STALE_TAKEOVER_BUFFER_MS

        const val ROOMS_COLLECTION = "rooms"
        const val ROOM_NAMES_COLLECTION = "roomNames"
        const val SOLVES_SUBCOLLECTION = "solves"
        const val USER_SESSIONS_COLLECTION = "userSessions"

        const val FIELD_UID = "uid"
        const val FIELD_USERNAME = "username"
        const val FIELD_JOINED_AT = "joinedAt"
        const val FIELD_LAST_HEARTBEAT_AT = "lastHeartbeatAt"
        const val FIELD_CONNECTED_USERS = "connectedUsers"
        const val FIELD_CONNECTED_USER_NAMES = "connectedUserNames"
        const val FIELD_CONNECTED_USERS_COUNT = "connectedUsersCount"
        const val FIELD_PARTICIPANT_NAMES = "participantNames"
        const val FIELD_KICKED_AT = "kickedAt"
        const val FIELD_ADMINISTRATOR_UID = "administratorUid"
        const val FIELD_ADMINISTRATOR_NAME = "administratorName"
        const val FIELD_CURRENT_SOLVE_NUMBER = "currentSolveNumber"

        const val FIELD_SOLVE_NUMBER = "solveNumber"
        const val FIELD_SCRAMBLE = "scramble"
        const val FIELD_REQUIRED_ACK_UIDS = "requiredAckUids"
        const val FIELD_ACKNOWLEDGED_BY = "acknowledgedBy"
        const val FIELD_RESULTS = "results"
        const val FIELD_CREATED_AT = "createdAt"

        const val FIELD_USER_UID = "userUid"
        const val FIELD_USER_NAME = "userName"
        const val FIELD_TIME_IN_MILLIS = "timeInMilliseconds"
        const val FIELD_PENALTY = "penalty"
        const val FIELD_SUBMITTED_AT = "submittedAt"

        const val FIELD_ACTIVE_ROOM_ID = "activeRoomId"
        const val FIELD_ROOM_ID = "roomId"
        const val FIELD_UPDATED_AT = "updatedAt"
    }
}
