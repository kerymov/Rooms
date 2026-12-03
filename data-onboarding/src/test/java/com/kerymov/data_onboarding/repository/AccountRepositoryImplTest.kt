package com.kerymov.data_onboarding.repository

import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.kerymov.data_onboarding.dataSources.LocalAccountDataSource
import com.kerymov.data_onboarding.dataSources.RemoteAccountDataSource
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_onboarding.exceptions.AuthException
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountRepositoryImplTest {

    private lateinit var remoteAccountDataSource: RemoteAccountDataSource
    private lateinit var localAccountDataSource: LocalAccountDataSource
    private lateinit var accountRepository: AccountRepositoryImpl

    @Before
    fun setUp() {
        remoteAccountDataSource = mockk()
        localAccountDataSource = mockk()
        accountRepository = AccountRepositoryImpl(
            remoteAccountDataSource,
            localAccountDataSource,
            Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `signIn returns Success when remoteDataSource succeeds`() = runBlocking {
        val email = "user@test.com"
        val password = "password"
        val token = "token123"
        val authResult = mockk<AuthResult>()
        val firebaseUser = mockk<FirebaseUser>()

        every { authResult.user } returns firebaseUser
        every { firebaseUser.displayName } returns "Username"
        every { firebaseUser.email } returns email
        coEvery { remoteAccountDataSource.signIn(email, password) } returns authResult
        coEvery { remoteAccountDataSource.getIdToken() } returns token
        coEvery { localAccountDataSource.saveUser(any(), any(), any()) } returns Unit

        val result = accountRepository.signInWithEmailAndPassword(email, password)

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 1) { remoteAccountDataSource.signIn(email, password) }
        coVerify(exactly = 1) { localAccountDataSource.saveUser("Username", token, 3600) }
    }

    @Test
    fun `signIn returns Error with InvalidCredentialsException on FirebaseAuthInvalidCredentialsException`() = runBlocking {
        val email = "user@test.com"
        val password = "password"
        val exception = mockk<FirebaseAuthInvalidCredentialsException>()

        coEvery { remoteAccountDataSource.signIn(email, password) } throws exception

        val result = accountRepository.signInWithEmailAndPassword(email, password)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(AuthException.InvalidCredentialsException, result.exception)
        coVerify(exactly = 0) { localAccountDataSource.saveUser(any(), any(), any()) }
    }

    @Test
    fun `signUp returns Success when remoteDataSource succeeds`() = runBlocking {
        val email = "user@test.com"
        val password = "password"
        val passwordConfirm = "password"
        val username = "Username"
        val token = "token123"
        val authResult = mockk<AuthResult>()
        val firebaseUser = mockk<FirebaseUser>()

        every { authResult.user } returns firebaseUser
        every { firebaseUser.email } returns email
        coEvery { remoteAccountDataSource.signUp(email, password, username) } returns authResult
        coEvery { remoteAccountDataSource.getIdToken() } returns token
        coEvery { localAccountDataSource.saveUser(any(), any(), any()) } returns Unit

        val result = accountRepository.signUpWithEmailAndPassword(email, password, passwordConfirm, username)

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 1) { remoteAccountDataSource.signUp(email, password, username) }
        coVerify(exactly = 1) { localAccountDataSource.saveUser(username, token, 3600) }
    }

    @Test
    fun `signUp returns Error with UserAlreadyExistsException on FirebaseAuthUserCollisionException`() = runBlocking {
        val email = "user@test.com"
        val password = "password"
        val passwordConfirm = "password"
        val username = "Username"
        val exception = mockk<FirebaseAuthUserCollisionException>()

        coEvery { remoteAccountDataSource.signUp(email, password, username) } throws exception

        val result = accountRepository.signUpWithEmailAndPassword(email, password, passwordConfirm, username)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(AuthException.UserAlreadyExistsException, result.exception)
        coVerify(exactly = 0) { localAccountDataSource.saveUser(any(), any(), any()) }
    }
}