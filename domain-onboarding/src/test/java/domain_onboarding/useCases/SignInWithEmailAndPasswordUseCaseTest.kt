package domain_onboarding.useCases

import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_onboarding.exceptions.AuthException
import com.kerymov.domain_onboarding.repository.AccountRepository
import com.kerymov.domain_onboarding.useCases.SignInWithEmailAndPasswordUseCase
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SignInWithEmailAndPasswordUseCaseTest {
    private lateinit var repository: AccountRepository
    private lateinit var useCase: SignInWithEmailAndPasswordUseCase

    @Before
    fun setUp() {
        repository = mockk()
        useCase = SignInWithEmailAndPasswordUseCase(repository)
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `signIn returns Success when repository returns Success`() = runBlocking {
        val username = "user"
        val password = "pass"

        coEvery { repository.signInWithEmailAndPassword(any(), any()) } returns BaseResult.Success(Unit)

        val result = useCase.invoke(username, password)

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 1) { repository.signInWithEmailAndPassword(username, password) }
    }

    @Test
    fun `signIn returns Error when repository returns Error`() = runBlocking {
        val username = "user"
        val password = "pass"
        val expectedException = AuthException.InvalidCredentialsException

        coEvery { repository.signInWithEmailAndPassword(any(), any()) } returns BaseResult.Error(expectedException)

        val result = useCase.invoke(username, password)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(expectedException, result.exception)
        coVerify(exactly = 1) { repository.signInWithEmailAndPassword(username, password) }
    }

    @Test
    fun `signIn returns Error when repository returns ConnectionException`() = runBlocking {
        val username = "user"
        val password = "pass"
        val cause = RuntimeException("Network error")
        val expectedException = CommonException.ConnectionException(cause)

        coEvery { repository.signInWithEmailAndPassword(any(), any()) } returns BaseResult.Error(expectedException)

        val result = useCase.invoke(username, password)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(expectedException, result.exception)
        coVerify(exactly = 1) { repository.signInWithEmailAndPassword(username, password) }
    }
}
