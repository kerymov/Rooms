package com.kerymov.ui_onboarding.viewModels

import app.cash.turbine.test
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_onboarding.useCases.SignInWithEmailAndPasswordUseCase
import com.kerymov.domain_onboarding.useCases.SignUpUseCase
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

class AuthViewModelTest {

    private val email = "user@test.com"
    private val username = "user"
    private val password = "password"
    private val passwordConfirm = "password"

    private lateinit var signInWithEmailAndPasswordUseCase: SignInWithEmailAndPasswordUseCase
    private lateinit var signUpUseCase: SignUpUseCase

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Before
    fun setUp() {
        signInWithEmailAndPasswordUseCase = mockk()
        signUpUseCase = mockk()
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `successful sign up updates uiState to Success`() = runTest {
        coEvery {
            signUpUseCase.invoke(email, password, passwordConfirm, username)
        } returns BaseResult.Success(Unit)

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signUp(email, password, password, username)
            assertTrue(awaitItem() is AuthUiState.Loading)

            assertTrue(awaitItem() is AuthUiState.Success)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signUpUseCase.invoke(any(), any(), any(), any())
        }
    }

    @Test
    fun `failed sign up updates uiState to Error`() = runTest {
        coEvery {
            signUpUseCase.invoke(email, password, passwordConfirm, username)
        } returns BaseResult.Error(CommonException.BackendException(500, "Server error"))

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signUp(email, password, password, username)
            assertTrue(awaitItem() is AuthUiState.Loading)

            val latestState = awaitItem()
            assertTrue(latestState is AuthUiState.Error)
            latestState as AuthUiState.Error
            assertEquals(500, latestState.code)
            assertEquals("Server error", latestState.message)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signUpUseCase.invoke(any(), any(), any(), any())
        }
    }

    @Test
    fun `failed with exception sign up updates uiState to Error`() = runTest {
        coEvery {
            signUpUseCase.invoke(email, password, passwordConfirm, username)
        } returns BaseResult.Error(CommonException.ConnectionException(RuntimeException("Network error")))

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signUp(email, password, password, username)
            assertTrue(awaitItem() is AuthUiState.Loading)

            val latestState = awaitItem()
            assertTrue(latestState is AuthUiState.Error)
            latestState as AuthUiState.Error
            assertEquals(null, latestState.code)
            assertEquals("Network connection error", latestState.message)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signUpUseCase.invoke(any(), any(), any(), any())
        }
    }

    @Test
    fun `successful sign in updates uiState to Success`() = runTest {
        coEvery {
            signInWithEmailAndPasswordUseCase.invoke(email, password)
        } returns BaseResult.Success(Unit)

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signIn(email, password)
            assertTrue(awaitItem() is AuthUiState.Loading)

            assertTrue(awaitItem() is AuthUiState.Success)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signInWithEmailAndPasswordUseCase.invoke(any(), any())
        }
    }

    @Test
    fun `failed sign in updates uiState to Error`() = runTest {
        coEvery {
            signInWithEmailAndPasswordUseCase.invoke(email, password)
        } returns BaseResult.Error(CommonException.BackendException(500, "Server error"))

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signIn(email, password)
            assertTrue(awaitItem() is AuthUiState.Loading)

            val latestState = awaitItem()
            assertTrue(latestState is AuthUiState.Error)
            latestState as AuthUiState.Error
            assertEquals(500, latestState.code)
            assertEquals("Server error", latestState.message)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signInWithEmailAndPasswordUseCase.invoke(any(), any())
        }
    }

    @Test
    fun `failed with exception sign in updates uiState to Error`() = runTest {
        coEvery {
            signInWithEmailAndPasswordUseCase.invoke(email, password)
        } returns BaseResult.Error(CommonException.ConnectionException(RuntimeException("Network error")))

        val authViewModel = AuthViewModel(signInWithEmailAndPasswordUseCase, signUpUseCase, mainDispatcherRule.testDispatcher)

        authViewModel.uiState.test {
            assertTrue(awaitItem() is AuthUiState.None)

            authViewModel.signIn(email, password)
            assertTrue(awaitItem() is AuthUiState.Loading)

            val latestState = awaitItem()
            assertTrue(latestState is AuthUiState.Error)
            latestState as AuthUiState.Error
            assertEquals(null, latestState.code)
            assertEquals("Network connection error", latestState.message)

            cancelAndIgnoreRemainingEvents()
        }

        coVerify(exactly = 1) {
            signInWithEmailAndPasswordUseCase.invoke(any(), any())
        }
    }
}
