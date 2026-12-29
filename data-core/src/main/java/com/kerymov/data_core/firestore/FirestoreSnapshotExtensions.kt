package com.kerymov.data_core.firestore

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.concurrent.Executor

fun <T> Query.observeSnapshots(
    executor: Executor = Dispatchers.IO.asExecutor(),
    mapper: (QuerySnapshot) -> T
): Flow<FirestoreSnapshot<T>> = callbackFlow {
    val registration = addSnapshotListener(executor, MetadataChanges.INCLUDE) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot == null) return@addSnapshotListener

        val mapped = runCatching { mapper(snapshot) }.getOrElse {
            close(it)
            return@addSnapshotListener
        }
        trySend(
            FirestoreSnapshot(
                data = mapped,
                isFromCache = snapshot.metadata.isFromCache,
                hasPendingWrites = snapshot.metadata.hasPendingWrites()
            )
        )
    }

    awaitClose { registration.remove() }
}

fun <T> DocumentReference.observeSnapshot(
    executor: Executor = Dispatchers.IO.asExecutor(),
    mapper: (DocumentSnapshot) -> T
): Flow<FirestoreSnapshot<T>> = callbackFlow {
    val registration = addSnapshotListener(executor, MetadataChanges.INCLUDE) { snapshot, error ->
        if (error != null) {
            close(error)
            return@addSnapshotListener
        }
        if (snapshot == null) return@addSnapshotListener

        val mapped = runCatching { mapper(snapshot) }.getOrElse {
            close(it)
            return@addSnapshotListener
        }
        trySend(
            FirestoreSnapshot(
                data = mapped,
                isFromCache = snapshot.metadata.isFromCache,
                hasPendingWrites = snapshot.metadata.hasPendingWrites()
            )
        )
    }

    awaitClose { registration.remove() }
}

suspend fun <T> Query.getFromServer(
    mapper: (QuerySnapshot) -> T
): T {
    val snapshot = get(Source.SERVER).await()
    return mapper(snapshot)
}

suspend fun <T> DocumentReference.getFromServer(
    mapper: (DocumentSnapshot) -> T
): T {
    val snapshot = get(Source.SERVER).await()
    return mapper(snapshot)
}
