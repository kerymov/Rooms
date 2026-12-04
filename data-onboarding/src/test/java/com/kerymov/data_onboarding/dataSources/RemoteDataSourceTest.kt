package com.kerymov.data_onboarding.dataSources

import com.google.android.gms.tasks.Task
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuth
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class RemoteDataSourceTest {

    private lateinit var firebaseAuth: FirebaseAuth
    private lateinit var remoteAccountDataSource: RemoteAccountDataSource

    @Before
    fun setUp() {
        firebaseAuth = mockk()
        remoteAccountDataSource = RemoteAccountDataSource(firebaseAuth)
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `signIn calls firebaseAuth`() = runBlocking {
        val email = "user@test.com"
        val password = "password"
        val expectedResult = mockk<AuthResult>()
        val task = mockk<Task<AuthResult>>()

        every { firebaseAuth.signInWithEmailAndPassword(email, password) } returns task
        every { task.isComplete } returns true
        every { task.isCanceled } returns false
        every { task.isSuccessful } returns true
        every { task.result } returns expectedResult
        every { task.exception } returns null

        val result = remoteAccountDataSource.signIn(email, password)

        assertEquals(expectedResult, result)
    }
}