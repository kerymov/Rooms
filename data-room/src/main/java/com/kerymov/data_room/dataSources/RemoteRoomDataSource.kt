package com.kerymov.data_room.dataSources

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.UserSessionFirestoreDto
import com.kerymov.data_room.models.mappers.STALE_USER_THRESHOLD_MS
import com.kerymov.data_room.models.mappers.activeUsers
import com.kerymov.data_room.models.mappers.isAdminStaleOrAbsent
import com.kerymov.domain_common_speedcubing.models.Penalty
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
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

    fun observeRoom(roomId: String): Flow<LiveRoomFirestoreDto?> = callbackFlow {
        val registration = roomDoc(roomId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                trySend(null)
            } else {
                val room = snapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = snapshot.id)
                trySend(room)
            }
        }

        awaitClose { registration.remove() }
    }

    fun observeCurrentSolve(roomId: String, solveNumber: Int): Flow<SolveFirestoreDto?> = callbackFlow {
        val registration = solveDoc(roomId, solveNumber).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                trySend(null)
            } else {
                trySend(snapshot.toObject(SolveFirestoreDto::class.java))
            }
        }

        awaitClose { registration.remove() }
    }

    fun observeUserSession(uid: String): Flow<UserSessionFirestoreDto?> = callbackFlow {
        val registration = userSessionDoc(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }

            if (snapshot == null || !snapshot.exists()) {
                trySend(null)
            } else {
                trySend(snapshot.toObject(UserSessionFirestoreDto::class.java))
            }
        }

        awaitClose { registration.remove() }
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
        val snapshot = userSessionDoc(uid).get().await()
        if (!snapshot.exists()) return null
        return snapshot.toObject(UserSessionFirestoreDto::class.java)?.activeRoomId
    }

    suspend fun joinRoom(
        roomId: String,
        uid: String,
        username: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        firestore.runTransaction { transaction ->
            val roomRef = roomDoc(roomId)
            val sessionRef = userSessionDoc(uid)

            val roomSnapshot = transaction.get(roomRef)
            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            val activeMap = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS)
            val alreadyConnected = room.connectedUsers.containsKey(uid)
            val canMutateRoomWide = room.administratorUid == uid ||
                room.isAdminStaleOrAbsent(nowMillis, STALE_USER_THRESHOLD_MS)

            if (!alreadyConnected && activeMap.size >= room.settings.usersLimit) {
                throw RoomFullDataException()
            }

            val selfEntry = mapOf(
                FIELD_UID to uid,
                FIELD_USERNAME to username,
                FIELD_JOINED_AT to (room.connectedUsers[uid]?.joinedAt ?: FieldValue.serverTimestamp()),
                FIELD_LAST_HEARTBEAT_AT to FieldValue.serverTimestamp()
            )

            val roomUpdates = mutableMapOf<String, Any>()

            if (canMutateRoomWide) {
                // Admin or empty/stale-admin takeover: allowed by scoped security rules to prune stale users & set admin
                val nextConnectedUsers = mutableMapOf<String, Any>()
                activeMap.forEach { (memberUid, member) ->
                    if (memberUid != uid) {
                        nextConnectedUsers[memberUid] = member.toFirestoreMap()
                    }
                }
                nextConnectedUsers[uid] = selfEntry

                val nextNames = buildList {
                    activeMap.values
                        .filter { it.uid != uid }
                        .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .forEach { add(it.username) }
                    add(username)
                }

                roomUpdates[FIELD_CONNECTED_USERS] = nextConnectedUsers
                roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextConnectedUsers.size
                roomUpdates["$FIELD_PARTICIPANT_NAMES.$uid"] = username

                if (room.kickedAt.containsKey(uid)) {
                    roomUpdates["$FIELD_KICKED_AT.$uid"] = FieldValue.delete()
                }

                // Rule #6: if only one user or admin absent/stale, joining user becomes admin
                if (nextConnectedUsers.size == 1 || room.isAdminStaleOrAbsent(nowMillis, STALE_USER_THRESHOLD_MS)) {
                    roomUpdates[FIELD_ADMINISTRATOR_UID] = uid
                    roomUpdates[FIELD_ADMINISTRATOR_NAME] = username
                }
            } else {
                // Standard non-admin join: strictly mutates only own keys + synced names/count
                val nextNames = buildList {
                    room.connectedUsers.values
                        .filter { it.uid != uid }
                        .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                        .forEach { add(it.username) }
                    add(username)
                }
                val nextCount = if (alreadyConnected) room.connectedUsers.size else room.connectedUsers.size + 1

                roomUpdates["$FIELD_CONNECTED_USERS.$uid"] = selfEntry
                roomUpdates["$FIELD_PARTICIPANT_NAMES.$uid"] = username
                roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextCount

                if (room.kickedAt.containsKey(uid)) {
                    roomUpdates["$FIELD_KICKED_AT.$uid"] = FieldValue.delete()
                }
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
                    val isAdmin = room.administratorUid == uid
                    val roomUpdates = mutableMapOf<String, Any>()

                    if (isAdmin) {
                        val remainingActive = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS)
                            .filterKeys { it != uid }

                        val nextConnectedUsers = remainingActive.mapValues { (_, user) ->
                            user.toFirestoreMap()
                        }
                        val nextNames = remainingActive.values
                            .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                            .map { it.username }

                        roomUpdates[FIELD_CONNECTED_USERS] = nextConnectedUsers
                        roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                        roomUpdates[FIELD_CONNECTED_USERS_COUNT] = nextConnectedUsers.size

                        // Rule #6 & #7: transfer admin randomly to another remaining participant (sole user if 1)
                        if (remainingActive.isNotEmpty()) {
                            val nextAdmin = remainingActive.values.random()
                            roomUpdates[FIELD_ADMINISTRATOR_UID] = nextAdmin.uid
                            roomUpdates[FIELD_ADMINISTRATOR_NAME] = nextAdmin.username
                        }
                        // If remainingActive is empty, keep room alive with 0 connected users (preserving admin fields)
                    } else {
                        // Non-admin leave: strictly mutate only own connectedUsers.<uid> + synced counts/names
                        val remaining = room.connectedUsers.filterKeys { it != uid }
                        val nextNames = remaining.values
                            .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                            .map { it.username }

                        roomUpdates["$FIELD_CONNECTED_USERS.$uid"] = FieldValue.delete()
                        roomUpdates[FIELD_CONNECTED_USER_NAMES] = nextNames
                        roomUpdates[FIELD_CONNECTED_USERS_COUNT] = remaining.size
                    }

                    transaction.update(roomRef, roomUpdates)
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
        roomDoc(roomId)
            .update("$FIELD_CONNECTED_USERS.$uid.$FIELD_LAST_HEARTBEAT_AT", FieldValue.serverTimestamp())
            .await()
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

            val activeMap = room.activeUsers(nowMillis, STALE_USER_THRESHOLD_MS)
            val hasStaleUsers = activeMap.size < room.connectedUsers.size
            val adminStaleOrAbsent = room.isAdminStaleOrAbsent(nowMillis, STALE_USER_THRESHOLD_MS)

            if (!hasStaleUsers && !adminStaleOrAbsent) return@runTransaction

            // Only admin (when active) or fallback caller (when admin is stale/absent) may prune
            val isAuthorized = room.administratorUid == callerUid || adminStaleOrAbsent
            if (!isAuthorized) return@runTransaction

            val nextConnectedUsers = activeMap.mapValues { (_, user) -> user.toFirestoreMap() }
            val nextNames = activeMap.values
                .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.username }

            val roomUpdates = mutableMapOf<String, Any>(
                FIELD_CONNECTED_USERS to nextConnectedUsers,
                FIELD_CONNECTED_USER_NAMES to nextNames,
                FIELD_CONNECTED_USERS_COUNT to nextConnectedUsers.size
            )

            if (activeMap.size == 1) {
                val soleUser = activeMap.values.first()
                roomUpdates[FIELD_ADMINISTRATOR_UID] = soleUser.uid
                roomUpdates[FIELD_ADMINISTRATOR_NAME] = soleUser.username
            } else if (activeMap.isNotEmpty() && !activeMap.containsKey(room.administratorUid)) {
                val nextAdmin = activeMap.values.random()
                roomUpdates[FIELD_ADMINISTRATOR_UID] = nextAdmin.uid
                roomUpdates[FIELD_ADMINISTRATOR_NAME] = nextAdmin.username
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

            if (!room.connectedUsers.containsKey(uid)) {
                throw UserNotInRoomDataException()
            }

            if (room.currentSolveNumber != solveNumber || !solveSnapshot.exists()) {
                throw RoundAlreadyAdvancedDataException()
            }

            val resultMap = mapOf(
                FIELD_USER_UID to uid,
                FIELD_USER_NAME to username,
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

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            if (room.currentSolveNumber != expectedCurrentSolveNumber) {
                // Idempotent no-op if already published by a prior attempt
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
            val targetSessionRef = userSessionDoc(targetUid)

            val roomSnapshot = transaction.get(roomRef)
            val targetSessionSnapshot = transaction.get(targetSessionRef)

            if (!roomSnapshot.exists()) {
                throw RoomNotFoundDataException()
            }

            val room = roomSnapshot.toObject(LiveRoomFirestoreDto::class.java)?.copy(id = roomSnapshot.id)
                ?: throw RoomNotFoundDataException()

            if (room.administratorUid != adminUid || targetUid == adminUid) {
                throw NotRoomAdminDataException()
            }

            val remaining = room.connectedUsers.filterKeys { it != targetUid }
            val nextNames = remaining.values
                .sortedBy { it.joinedAt?.toDate()?.time ?: Long.MAX_VALUE }
                .map { it.username }

            val roomUpdates = mapOf<String, Any>(
                "$FIELD_CONNECTED_USERS.$targetUid" to FieldValue.delete(),
                FIELD_CONNECTED_USER_NAMES to nextNames,
                FIELD_CONNECTED_USERS_COUNT to remaining.size,
                "$FIELD_KICKED_AT.$targetUid" to FieldValue.serverTimestamp()
            )

            transaction.update(roomRef, roomUpdates)

            if (targetSessionSnapshot.exists() &&
                targetSessionSnapshot.getString(FIELD_ACTIVE_ROOM_ID) == roomId
            ) {
                transaction.update(
                    targetSessionRef,
                    mapOf(
                        FIELD_ACTIVE_ROOM_ID to null,
                        FIELD_UPDATED_AT to FieldValue.serverTimestamp()
                    )
                )
            }
            Unit
        }.await()
    }

    suspend fun transferAdminRights(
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

            if (room.administratorUid != adminUid) {
                throw NotRoomAdminDataException()
            }

            val targetUser = room.connectedUsers[targetUid] ?: throw UserNotInRoomDataException()

            transaction.update(
                roomRef,
                mapOf(
                    FIELD_ADMINISTRATOR_UID to targetUser.uid,
                    FIELD_ADMINISTRATOR_NAME to targetUser.username
                )
            )
            Unit
        }.await()
    }

    private fun com.kerymov.data_room.models.ConnectedUserFirestoreDto.toFirestoreMap(): Map<String, Any?> {
        return mapOf(
            FIELD_UID to uid,
            FIELD_USERNAME to username,
            FIELD_JOINED_AT to joinedAt,
            FIELD_LAST_HEARTBEAT_AT to lastHeartbeatAt
        )
    }

    private companion object {
        const val ROOMS_COLLECTION = "rooms"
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
        const val FIELD_UPDATED_AT = "updatedAt"
    }
}
