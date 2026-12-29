package com.kerymov.data_core.firestore

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.kerymov.domain_core.exceptions.AppException
import com.kerymov.domain_core.exceptions.CommonException
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FirestoreExceptionMapperTest {

    private val mapper = FirestoreExceptionMapper()

    @Test
    fun `maps UNAVAILABLE and DEADLINE_EXCEEDED to ConnectionException`() {
        val unavailable = mockk<FirebaseFirestoreException> {
            every { code } returns FirebaseFirestoreException.Code.UNAVAILABLE
        }
        val deadline = mockk<FirebaseFirestoreException> {
            every { code } returns FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
        }

        assertTrue(mapper.map(unavailable) is CommonException.ConnectionException)
        assertTrue(mapper.map(deadline) is CommonException.ConnectionException)
    }

    @Test
    fun `maps IOException and FirebaseNetworkException to ConnectionException`() {
        val ioException = IOException("socket closed")
        val firebaseNetworkException = mockk<FirebaseNetworkException>()

        val mappedIo = mapper.map(ioException)
        val mappedFirebaseNetwork = mapper.map(firebaseNetworkException)

        assertTrue(mappedIo is CommonException.ConnectionException)
        assertEquals(ioException, (mappedIo as CommonException.ConnectionException).cause)
        assertTrue(mappedFirebaseNetwork is CommonException.ConnectionException)
        assertEquals(firebaseNetworkException, (mappedFirebaseNetwork as CommonException.ConnectionException).cause)
    }

    @Test
    fun `maps non-network runtime exceptions to UnknownException rather than ConnectionException`() {
        val illegalState = IllegalStateException("deserialization failure")

        val mapped = mapper.map(illegalState)

        assertFalse(mapped is CommonException.ConnectionException)
        assertEquals(CommonException.UnknownException, mapped)
    }

    @Test
    fun `maps other Firestore errors to BackendException`() {
        val failedPrecondition = mockk<FirebaseFirestoreException> {
            every { code } returns FirebaseFirestoreException.Code.FAILED_PRECONDITION
            every { message } returns "Missing index"
        }

        val mapped = mapper.map(failedPrecondition)
        assertTrue(mapped is CommonException.BackendException)
        mapped as CommonException.BackendException
        assertEquals(FirebaseFirestoreException.Code.FAILED_PRECONDITION.value(), mapped.statusCode)
        assertEquals("Missing index", mapped.message)
    }

    @Test
    fun `prefers featureOverride before default Firestore mapping`() {
        val customException = object : AppException {}
        val permissionDenied = mockk<FirebaseFirestoreException> {
            every { code } returns FirebaseFirestoreException.Code.PERMISSION_DENIED
        }

        val mapped = mapper.map(permissionDenied) { throwable ->
            if (throwable is FirebaseFirestoreException &&
                throwable.code == FirebaseFirestoreException.Code.PERMISSION_DENIED
            ) {
                customException
            } else {
                null
            }
        }

        assertEquals(customException, mapped)
    }
}
