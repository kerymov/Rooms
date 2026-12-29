package com.kerymov.data_core.firestore

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.exceptions.CommonException
import java.io.IOException

class FirestoreExceptionMapper {

    fun map(
        throwable: Throwable,
        featureOverride: (Throwable) -> AppException? = { null }
    ): AppException {
        featureOverride(throwable)?.let { return it }

        return when (throwable) {
            is FirebaseFirestoreException -> when (throwable.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> {
                    CommonException.ConnectionException(throwable)
                }

                else -> {
                    CommonException.BackendException(
                        statusCode = throwable.code.value(),
                        message = throwable.message
                    )
                }
            }

            is IOException,
            is FirebaseNetworkException -> CommonException.ConnectionException(throwable)

            else -> CommonException.UnknownException
        }
    }
}
