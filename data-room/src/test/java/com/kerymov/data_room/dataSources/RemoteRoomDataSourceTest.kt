package com.kerymov.data_room.dataSources

import app.cash.turbine.test
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SnapshotMetadata
import com.google.firebase.firestore.Transaction
import com.kerymov.data_room.models.ConnectedUserFirestoreDto
import com.kerymov.data_room.models.LiveRoomFirestoreDto
import com.kerymov.data_room.models.LiveRoomSettingsFirestoreDto
import com.kerymov.data_room.models.SolveFirestoreDto
import com.kerymov.data_room.models.SolveResultFirestoreDto
import com.kerymov.data_room.models.UserSessionFirestoreDto
import com.kerymov.domain_common_speedcubing.models.Penalty
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Date
import java.util.concurrent.Executor

class RemoteRoomDataSourceTest {

    private lateinit var firestore: FirebaseFirestore
    private lateinit var roomsCollection: CollectionReference
    private lateinit var roomNamesCollection: CollectionReference
    private lateinit var userSessionsCollection: CollectionReference
    private lateinit var solvesCollection: CollectionReference
    private lateinit var roomDocRef: DocumentReference
    private lateinit var roomNameDocRef: DocumentReference
    private lateinit var sessionDocRef: DocumentReference
    private lateinit var solveDocRef: DocumentReference
    private lateinit var dataSource: RemoteRoomDataSource

    private val nowMillis = 1_700_000_500_000L

    @Before
    fun setUp() {
        firestore = mockk(relaxed = true)
        roomsCollection = mockk(relaxed = true)
        roomNamesCollection = mockk(relaxed = true)
        userSessionsCollection = mockk(relaxed = true)
        solvesCollection = mockk(relaxed = true)
        roomDocRef = mockk(relaxed = true)
        roomNameDocRef = mockk(relaxed = true)
        sessionDocRef = mockk(relaxed = true)
        solveDocRef = mockk(relaxed = true)

        every { firestore.collection("rooms") } returns roomsCollection
        every { firestore.collection("roomNames") } returns roomNamesCollection
        every { firestore.collection("userSessions") } returns userSessionsCollection
        every { roomsCollection.document("room-1") } returns roomDocRef
        every { roomNamesCollection.document(any()) } returns roomNameDocRef
        every { userSessionsCollection.document(any()) } returns sessionDocRef
        every { roomDocRef.collection("solves") } returns solvesCollection
        every { solvesCollection.document(any()) } returns solveDocRef

        dataSource = RemoteRoomDataSource(firestore)
    }

    @Test
    fun `joinRoom does not attempt stale-admin takeover within 15s clock-skew buffer`() = runTest {
        val adminAt160s = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 300_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 160_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            administratorName = "Admin",
            connectedUsers = mapOf("admin-uid" to adminAt160s),
            settings = LiveRoomSettingsFirestoreDto(usersLimit = 10)
        )

        val sessionSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val capturedUpdates = mutableListOf<Map<String, Any>>()
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(sessionDocRef) } returns sessionSnapshot
            every { get(roomDocRef) } returns roomSnapshot
            every { update(roomDocRef, any<Map<String, Any>>()) } answers {
                capturedUpdates.add(secondArg())
                this@mockk
            }
        }

        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            val fn = firstArg<Transaction.Function<Unit>>()
            fn.apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.joinRoom("room-1", "uid-2", "Bob", nowMillis = nowMillis)

        assertTrue(capturedUpdates.size == 1)
        val updates = capturedUpdates.single()
        assertFalse(updates.containsKey("administratorUid"))
        assertTrue(updates.containsKey("connectedUsers.uid-2"))
    }

    @Test
    fun `joinRoom retries with standard non-admin join when speculative stale-admin takeover gets PERMISSION_DENIED`() = runTest {
        val staleAdminAt170s = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 300_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 170_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            administratorName = "Admin",
            connectedUsers = mapOf("admin-uid" to staleAdminAt170s),
            settings = LiveRoomSettingsFirestoreDto(usersLimit = 10)
        )

        val sessionSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val capturedUpdates = mutableListOf<Map<String, Any>>()
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(sessionDocRef) } returns sessionSnapshot
            every { get(roomDocRef) } returns roomSnapshot
            every { update(roomDocRef, any<Map<String, Any>>()) } answers {
                capturedUpdates.add(secondArg())
                this@mockk
            }
        }

        var attempt = 0
        val permissionDenied = mockk<FirebaseFirestoreException> {
            every { code } returns FirebaseFirestoreException.Code.PERMISSION_DENIED
        }

        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            attempt++
            val fn = firstArg<Transaction.Function<Unit>>()
            fn.apply(transaction)
            if (attempt == 1) {
                Tasks.forException(permissionDenied)
            } else {
                Tasks.forResult(Unit)
            }
        }

        dataSource.joinRoom("room-1", "uid-2", "Bob", nowMillis = nowMillis)

        assertTrue(capturedUpdates.size == 2)
        // First attempt tried speculative takeover (Rule #4)
        assertTrue(capturedUpdates[0].containsKey("administratorUid"))
        // Retry fell back to standard non-admin join (Rule #3)
        assertFalse(capturedUpdates[1].containsKey("administratorUid"))
        assertTrue(capturedUpdates[1].containsKey("connectedUsers.uid-2"))
    }

    @Test
    fun `pruneStaleUsers respects 15s clock-skew buffer and only prunes users older than 165s`() = runTest {
        val activeAdmin = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 300_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val userWithinBuffer = ConnectedUserFirestoreDto(
            uid = "uid-2",
            username = "Bob",
            joinedAt = Timestamp(Date(nowMillis - 200_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 160_000L))
        )
        val userPastBuffer = ConnectedUserFirestoreDto(
            uid = "uid-2",
            username = "Bob",
            joinedAt = Timestamp(Date(nowMillis - 200_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 170_000L))
        )

        var currentRoom = LiveRoomFirestoreDto(
            id = "room-1",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("admin-uid" to activeAdmin, "uid-2" to userWithinBuffer)
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } answers { currentRoom }
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        // At 160s (within 150s + 15s buffer) -> must NOT prune
        dataSource.pruneStaleUsers("room-1", "admin-uid", nowMillis = nowMillis)
        verify(exactly = 0) { transaction.update(roomDocRef, any<Map<String, Any>>()) }

        // At 170s (beyond 165s buffer) -> MUST prune
        currentRoom = currentRoom.copy(
            connectedUsers = mapOf("admin-uid" to activeAdmin, "uid-2" to userPastBuffer)
        )
        dataSource.pruneStaleUsers("room-1", "admin-uid", nowMillis = nowMillis)
        verify(exactly = 1) { transaction.update(roomDocRef, any<Map<String, Any>>()) }
    }

    @Test
    fun `submitSolveResult is idempotent no-op when user already submitted result`() = runTest {
        val activeUser = ConnectedUserFirestoreDto(
            uid = "uid-1",
            username = "Alice",
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            administratorUid = "uid-1",
            connectedUsers = mapOf("uid-1" to activeUser),
            currentSolveNumber = 1
        )
        val existingSolve = SolveFirestoreDto(
            solveNumber = 1,
            scramble = "R U R' U'",
            results = mapOf(
                "uid-1" to SolveResultFirestoreDto("uid-1", "Alice", 9_500L, Penalty.NO_PENALTY.name)
            )
        )

        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val solveSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { toObject(SolveFirestoreDto::class.java) } returns existingSolve
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(solveDocRef) } returns solveSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.submitSolveResult(
            roomId = "room-1",
            solveNumber = 1,
            uid = "uid-1",
            username = "Alice",
            timeInMilliseconds = 8_000L,
            penalty = Penalty.NO_PENALTY
        )

        verify(exactly = 0) { transaction.update(solveDocRef, any<String>(), any()) }
    }

    @Test
    fun `observeUserSession emits cache metadata followed by server snapshot`() = runTest {
        val listenerSlot = slot<EventListener<DocumentSnapshot>>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        every {
            sessionDocRef.addSnapshotListener(any<Executor>(), MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val cacheMetadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns true
            every { hasPendingWrites() } returns false
        }
        val serverMetadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns false
            every { hasPendingWrites() } returns false
        }

        val staleCacheSnapshot = mockk<DocumentSnapshot> {
            every { metadata } returns cacheMetadata
            every { exists() } returns true
            every { toObject(UserSessionFirestoreDto::class.java) } returns
                UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-old")
        }
        val freshServerSnapshot = mockk<DocumentSnapshot> {
            every { metadata } returns serverMetadata
            every { exists() } returns true
            every { toObject(UserSessionFirestoreDto::class.java) } returns
                UserSessionFirestoreDto(uid = "uid-1", activeRoomId = "room-new")
        }

        dataSource.observeUserSession("uid-1").test {
            listenerSlot.captured.onEvent(staleCacheSnapshot, null)
            val cached = awaitItem()
            assertTrue(cached.isFromCache)
            assertEquals("room-old", cached.data?.activeRoomId)

            listenerSlot.captured.onEvent(freshServerSnapshot, null)
            val fresh = awaitItem()
            assertFalse(fresh.isFromCache)
            assertEquals("room-new", fresh.data?.activeRoomId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `observeRoom emits cache metadata followed by fresh server snapshot`() = runTest {
        val listenerSlot = slot<EventListener<DocumentSnapshot>>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        every {
            roomDocRef.addSnapshotListener(any<Executor>(), MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val cacheMetadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns true
            every { hasPendingWrites() } returns false
        }
        val serverMetadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns false
            every { hasPendingWrites() } returns false
        }

        val staleMissingCacheSnapshot = mockk<DocumentSnapshot> {
            every { metadata } returns cacheMetadata
            every { exists() } returns false
        }
        val freshServerSnapshot = mockk<DocumentSnapshot> {
            every { metadata } returns serverMetadata
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns
                LiveRoomFirestoreDto(id = "room-1", name = "Room 1")
        }

        dataSource.observeRoom("room-1").test {
            listenerSlot.captured.onEvent(staleMissingCacheSnapshot, null)
            val cached = awaitItem()
            assertTrue(cached.isFromCache)
            assertEquals(null, cached.data)

            listenerSlot.captured.onEvent(freshServerSnapshot, null)
            val fresh = awaitItem()
            assertFalse(fresh.isFromCache)
            assertEquals("room-1", fresh.data?.id)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `deleteRoom deletes room doc, existing roomNames doc, and clears activeRoomId for admin`() = runTest {
        val adminEntry = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("admin-uid" to adminEntry),
            normalizedNameHash = "name-hash-1"
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { getString("activeRoomId") } returns "room-1"
        }
        val nameSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { getString("roomId") } returns "room-1"
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
            every { get(roomNameDocRef) } returns nameSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")

        verify(exactly = 1) { transaction.get(roomNameDocRef) }
        verify(exactly = 1) { transaction.delete(roomDocRef) }
        verify(exactly = 1) { transaction.delete(roomNameDocRef) }
        verify(exactly = 1) {
            transaction.update(
                sessionDocRef,
                match<Map<String, Any>> { it["activeRoomId"] == null }
            )
        }
    }

    @Test
    fun `deleteRoom skips deleting roomNames doc when owned by a different room`() = runTest {
        val adminEntry = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("admin-uid" to adminEntry),
            normalizedNameHash = "name-hash-1"
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns false
        }
        val nameSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { getString("roomId") } returns "other-room-id"
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
            every { get(roomNameDocRef) } returns nameSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")

        verify(exactly = 1) { transaction.delete(roomDocRef) }
        verify(exactly = 0) { transaction.delete(roomNameDocRef) }
    }

    @Test
    fun `deleteRoom skips deleting roomNames doc when missing`() = runTest {
        val adminEntry = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("admin-uid" to adminEntry),
            normalizedNameHash = "missing-hash"
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns false
        }
        val nameSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns false
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
            every { get(roomNameDocRef) } returns nameSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")

        verify(exactly = 1) { transaction.delete(roomDocRef) }
        verify(exactly = 0) { transaction.delete(roomNameDocRef) }
        verify(exactly = 0) { transaction.update(sessionDocRef, any<Map<String, Any>>()) }
    }

    @Test
    fun `deleteRoom skips roomNames lookup when normalizedNameHash is blank`() = runTest {
        val adminEntry = ConnectedUserFirestoreDto(
            uid = "admin-uid",
            username = "Admin",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("admin-uid" to adminEntry),
            normalizedNameHash = ""
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns false
        }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")

        verify(exactly = 0) { transaction.get(roomNameDocRef) }
        verify(exactly = 1) { transaction.delete(roomDocRef) }
        verify(exactly = 0) { transaction.delete(roomNameDocRef) }
    }

    @Test(expected = NotRoomAdminDataException::class)
    fun `deleteRoom throws NotRoomAdminDataException when caller is connected non-admin`() = runTest {
        val nonAdminEntry = ConnectedUserFirestoreDto(
            uid = "user-2",
            username = "Bob",
            joinedAt = Timestamp(Date(nowMillis - 60_000L)),
            lastHeartbeatAt = Timestamp(Date(nowMillis - 5_000L))
        )
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = mapOf("user-2" to nonAdminEntry)
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "user-2")
    }

    @Test(expected = UserNotInRoomDataException::class)
    fun `deleteRoom throws UserNotInRoomDataException when caller is not connected`() = runTest {
        val room = LiveRoomFirestoreDto(
            id = "room-1",
            name = "Test",
            administratorUid = "admin-uid",
            connectedUsers = emptyMap()
        )
        val roomSnapshot = mockk<DocumentSnapshot> {
            every { exists() } returns true
            every { id } returns "room-1"
            every { toObject(LiveRoomFirestoreDto::class.java) } returns room
        }
        val sessionSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")
    }

    @Test(expected = RoomNotFoundDataException::class)
    fun `deleteRoom throws RoomNotFoundDataException when room does not exist`() = runTest {
        val roomSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val sessionSnapshot = mockk<DocumentSnapshot> { every { exists() } returns false }
        val transaction = mockk<Transaction>(relaxed = true) {
            every { get(roomDocRef) } returns roomSnapshot
            every { get(sessionDocRef) } returns sessionSnapshot
        }
        every { firestore.runTransaction(any<Transaction.Function<Unit>>()) } answers {
            firstArg<Transaction.Function<Unit>>().apply(transaction)
            Tasks.forResult(Unit)
        }

        dataSource.deleteRoom("room-1", "admin-uid")
    }
}
