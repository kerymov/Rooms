package com.kerymov.data_core.firestore

data class FirestoreSnapshot<out T>(
    val data: T,
    val isFromCache: Boolean,
    val hasPendingWrites: Boolean,
)
