package com.kerymov.data_core.firestore

import app.cash.turbine.test
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.EventListener
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SnapshotMetadata
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executor

class FirestoreSnapshotExtensionsTest {

    @Test
    fun `Query observeSnapshots uses executor and MetadataChanges INCLUDE and forwards metadata and cleanup`() = runTest {
        val query = mockk<Query>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        val listenerSlot = slot<EventListener<QuerySnapshot>>()
        val executor = Executor { it.run() }

        every {
            query.addSnapshotListener(executor, MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val metadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns true
            every { hasPendingWrites() } returns true
        }
        val querySnapshot = mockk<QuerySnapshot> {
            every { getMetadata() } returns metadata
        }

        query.observeSnapshots(executor = executor) { listOf("room-1") }.test {
            listenerSlot.captured.onEvent(querySnapshot, null)

            val emission = awaitItem()
            assertEquals(listOf("room-1"), emission.data)
            assertTrue(emission.isFromCache)
            assertTrue(emission.hasPendingWrites)

            cancelAndIgnoreRemainingEvents()
        }

        verify(exactly = 1) { query.addSnapshotListener(executor, MetadataChanges.INCLUDE, any()) }
        verify(exactly = 1) { registration.remove() }
    }

    @Test
    fun `Query observeSnapshots closes flow cleanly when mapper throws`() = runTest {
        val query = mockk<Query>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        val listenerSlot = slot<EventListener<QuerySnapshot>>()
        val executor = Executor { it.run() }

        every {
            query.addSnapshotListener(executor, MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val querySnapshot = mockk<QuerySnapshot>(relaxed = true)
        val mappingError = IllegalStateException("bad dto")

        query.observeSnapshots<List<String>>(executor = executor) {
            throw mappingError
        }.test {
            listenerSlot.captured.onEvent(querySnapshot, null)

            val err = awaitError()
            assertTrue(err is IllegalStateException)
            assertEquals("bad dto", err.message)
        }

        verify(exactly = 1) { registration.remove() }
    }

    @Test
    fun `DocumentReference observeSnapshot uses executor and MetadataChanges INCLUDE and propagates errors`() = runTest {
        val docRef = mockk<DocumentReference>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        val listenerSlot = slot<EventListener<DocumentSnapshot>>()
        val executor = Executor { it.run() }

        every {
            docRef.addSnapshotListener(executor, MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val metadata = mockk<SnapshotMetadata> {
            every { isFromCache } returns false
            every { hasPendingWrites() } returns false
        }
        val docSnapshot = mockk<DocumentSnapshot> {
            every { getMetadata() } returns metadata
            every { exists() } returns false
        }
        val firestoreError = FirebaseFirestoreException(
            "unavailable",
            FirebaseFirestoreException.Code.UNAVAILABLE
        )

        docRef.observeSnapshot(executor = executor) { snap -> if (snap.exists()) "doc" else null }.test {
            listenerSlot.captured.onEvent(docSnapshot, null)

            val emission = awaitItem()
            assertEquals(null, emission.data)
            assertFalse(emission.isFromCache)
            assertFalse(emission.hasPendingWrites)

            listenerSlot.captured.onEvent(null, firestoreError)
            val err = awaitError()
            assertEquals(firestoreError, err)
        }

        verify(exactly = 1) { docRef.addSnapshotListener(executor, MetadataChanges.INCLUDE, any()) }
        verify(exactly = 1) { registration.remove() }
    }

    @Test
    fun `DocumentReference observeSnapshot closes flow cleanly when mapper throws`() = runTest {
        val docRef = mockk<DocumentReference>()
        val registration = mockk<ListenerRegistration>(relaxed = true)
        val listenerSlot = slot<EventListener<DocumentSnapshot>>()
        val executor = Executor { it.run() }

        every {
            docRef.addSnapshotListener(executor, MetadataChanges.INCLUDE, capture(listenerSlot))
        } returns registration

        val docSnapshot = mockk<DocumentSnapshot>(relaxed = true)
        val mappingError = IllegalArgumentException("invalid field")

        docRef.observeSnapshot<String>(executor = executor) {
            throw mappingError
        }.test {
            listenerSlot.captured.onEvent(docSnapshot, null)

            val err = awaitError()
            assertTrue(err is IllegalArgumentException)
            assertEquals("invalid field", err.message)
        }

        verify(exactly = 1) { registration.remove() }
    }
}
