package domain_onboarding.useCases

import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_onboarding.exceptions.AuthException
import com.kerymov.domain_onboarding.repository.AccountRepository
import com.kerymov.domain_onboarding.useCases.SignUpUseCase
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

class SignUpUseCaseTest {

    private lateinit var repository: AccountRepository
    private lateinit var useCase: SignUpUseCase

    @Before
    fun setUp() {
        repository = mockk()
        useCase = SignUpUseCase(repository)
    }

    @After
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `signUp returns Success when repository returns Success`() = runBlocking {
        val email = "user@test.com"
        val username = "user"
        val password = "pass"
        val passwordConfirm = "pass"

        coEvery { repository.signUpWithEmailAndPassword(any(), any(), any(), any()) } returns BaseResult.Success(Unit)

        val result = useCase.invoke(email, password, passwordConfirm, username)

        assertTrue(result is BaseResult.Success)
        coVerify(exactly = 1) { repository.signUpWithEmailAndPassword(email, password, passwordConfirm, username) }
    }

    @Test
    fun `signUp returns Error when repository returns Error`() = runBlocking {
        val email = "user@test.com"
        val username = "user"
        val password = "pass"
        val passwordConfirm = "pass"
        val expectedException = AuthException.UserAlreadyExistsException

        coEvery { repository.signUpWithEmailAndPassword(any(), any(), any(), any()) } returns BaseResult.Error(expectedException)

        val result = useCase.invoke(email, password, passwordConfirm, username)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(expectedException, result.exception)
        coVerify(exactly = 1) { repository.signUpWithEmailAndPassword(email, password, passwordConfirm, username) }
    }

    @Test
    fun `signUp returns Error when repository returns ConnectionException`() = runBlocking {
        val email = "user@test.com"
        val username = "user"
        val password = "pass"
        val passwordConfirm = "pass"
        val cause = RuntimeException("Network error")
        val expectedException = CommonException.ConnectionException(cause)

        coEvery { repository.signUpWithEmailAndPassword(any(), any(), any(), any()) } returns BaseResult.Error(expectedException)

        val result = useCase.invoke(email, password, passwordConfirm, username)

        assertTrue(result is BaseResult.Error)
        result as BaseResult.Error
        assertEquals(expectedException, result.exception)
        coVerify(exactly = 1) { repository.signUpWithEmailAndPassword(email, password, passwordConfirm, username) }
    }
}
