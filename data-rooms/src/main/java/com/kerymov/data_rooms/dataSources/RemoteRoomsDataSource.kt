package com.kerymov.data_rooms.dataSources

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.kerymov.data_core.firestore.FirestoreSnapshot
import com.kerymov.data_core.firestore.getFromServer
import com.kerymov.data_core.firestore.observeSnapshots
import com.kerymov.data_rooms.models.RoomFirestoreDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class RoomAlreadyExistsFirestoreException : Exception("Room with provided name already exists")
class RoomNotFoundFirestoreException : Exception("Room not found")
class UnauthorizedFirestoreException : Exception("User is not authorized to perform this action")

class RemoteRoomsDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private val roomsCollection
        get() = firestore.collection(ROOMS_COLLECTION)

    private val roomNamesCollection
        get() = firestore.collection(ROOM_NAMES_COLLECTION)

    private val orderedRoomsQuery
        get() = roomsCollection.orderBy(FIELD_CREATED_AT, Query.Direction.DESCENDING)

    fun observeRooms(): Flow<FirestoreSnapshot<List<RoomFirestoreDto>>> {
        return orderedRoomsQuery.observeSnapshots { snapshot ->
            snapshot.documents.mapNotNull { doc ->
                doc.toObject(RoomFirestoreDto::class.java)?.copy(id = doc.id)
            }
        }
    }

    suspend fun fetchRoomsFromServer(): List<RoomFirestoreDto> {
        return orderedRoomsQuery.getFromServer { snapshot ->
            snapshot.documents.mapNotNull { doc ->
                doc.toObject(RoomFirestoreDto::class.java)?.copy(id = doc.id)
            }
        }
    }

    suspend fun createRoom(room: RoomFirestoreDto): RoomFirestoreDto {
        return firestore.runTransaction { transaction ->
            val nameRef = roomNamesCollection.document(room.normalizedNameHash)
            val existingName = transaction.get(nameRef)
            if (existingName.exists()) {
                throw RoomAlreadyExistsFirestoreException()
            }

            val roomRef = roomsCollection.document()
            val nameReservation = mapOf(
                FIELD_ROOM_ID to roomRef.id,
                FIELD_ADMINISTRATOR_UID to room.administratorUid,
                FIELD_CREATED_AT to FieldValue.serverTimestamp()
            )

            transaction.set(nameRef, nameReservation)
            transaction.set(roomRef, room)

            room.copy(id = roomRef.id)
        }.await()
    }

    suspend fun getRoomById(roomId: String): RoomFirestoreDto? {
        val snapshot = roomsCollection.document(roomId).get().await()
        if (!snapshot.exists()) return null
        return snapshot.toObject(RoomFirestoreDto::class.java)?.copy(id = snapshot.id)
    }

    suspend fun deleteRoom(roomId: String, currentUserUid: String): Boolean {
        return firestore.runTransaction { transaction ->
            val roomRef = roomsCollection.document(roomId)
            val snapshot = transaction.get(roomRef)
            if (!snapshot.exists()) {
                throw RoomNotFoundFirestoreException()
            }

            val room = snapshot.toObject(RoomFirestoreDto::class.java)
                ?: throw RoomNotFoundFirestoreException()

            if (room.administratorUid != currentUserUid) {
                throw UnauthorizedFirestoreException()
            }

            transaction.delete(roomRef)
            if (room.normalizedNameHash.isNotBlank()) {
                transaction.delete(roomNamesCollection.document(room.normalizedNameHash))
            }

            true
        }.await()
    }

    private companion object {
        const val ROOMS_COLLECTION = "rooms"
        const val ROOM_NAMES_COLLECTION = "roomNames"
        const val FIELD_CREATED_AT = "createdAt"
        const val FIELD_ROOM_ID = "roomId"
        const val FIELD_ADMINISTRATOR_UID = "administratorUid"
    }
}
