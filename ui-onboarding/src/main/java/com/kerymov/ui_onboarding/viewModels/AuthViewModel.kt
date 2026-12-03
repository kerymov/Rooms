package com.kerymov.ui_onboarding.viewModels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerymov.domain_core.exceptions.CommonException
import com.kerymov.domain_core.utils.BaseResult
import com.kerymov.domain_core.utils.coroutines.MainImmediateDispatcher
import com.kerymov.domain_onboarding.exceptions.AuthException
import com.kerymov.domain_onboarding.useCases.SignInWithEmailAndPasswordUseCase
import com.kerymov.domain_onboarding.useCases.SignUpUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class AuthUiState {

    data object Success : AuthUiState()
    class Error(val code: Int?, val message: String?) : AuthUiState()
    data object Loading : AuthUiState()
    data object None : AuthUiState()
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val signInWithEmailAndPasswordUseCase: SignInWithEmailAndPasswordUseCase,
    private val signUpUseCase: SignUpUseCase,
    @MainImmediateDispatcher private val dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate
): ViewModel() {
    private val _uiState: MutableStateFlow<AuthUiState> = MutableStateFlow(AuthUiState.None)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun signUp(
        email: String,
        password: String,
        passwordConfirm: String,
        username: String
    ) {
        viewModelScope.launch(context = dispatcher) {
            _uiState.value = AuthUiState.Loading

            val result = signUpUseCase.invoke(email, password, passwordConfirm, username)

            _uiState.value = when (result) {
                is BaseResult.Success -> AuthUiState.Success
                is BaseResult.Error -> {
                    when (val exception = result.exception) {
                        is AuthException.UserAlreadyExistsException -> AuthUiState.Error(
                            code = null,
                            message = "User with this email already exists"
                        )
                        is AuthException.InvalidCredentialsException -> AuthUiState.Error(
                            code = null,
                            message = "Invalid email or password"
                        )
                        is CommonException.ConnectionException -> AuthUiState.Error(
                            code = null,
                            message = "Network connection error"
                        )
                        is CommonException.BackendException -> AuthUiState.Error(
                            code = exception.statusCode,
                            message = exception.message
                        )
                        else -> AuthUiState.Error(
                            code = null,
                            message = "Unknown error"
                        )

                    }
                }
                else -> AuthUiState.Error(
                    code = null,
                    message = "Unknown error"
                )
            }
        }
    }

    fun signIn(
        email: String,
        password: String
    ) {
        viewModelScope.launch(context = dispatcher) {
            _uiState.value = AuthUiState.Loading

            val result = signInWithEmailAndPasswordUseCase.invoke(email, password)

            _uiState.value = when (result) {
                is BaseResult.Success -> AuthUiState.Success
                is BaseResult.Error -> {
                    when (val exception = result.exception) {
                        is AuthException.InvalidCredentialsException -> AuthUiState.Error(
                            code = null,
                            message = "Invalid email or password"
                        )
                        is CommonException.ConnectionException -> AuthUiState.Error(
                            code = null,
                            message = "Network connection error"
                        )
                        is CommonException.BackendException -> AuthUiState.Error(
                            code = exception.statusCode,
                            message = exception.message
                        )
                        else -> AuthUiState.Error(
                            code = null,
                            message = "Unknown error"
                        )

                    }
                }
                else -> AuthUiState.Error(
                    code = null,
                    message = "Unknown error"
                )
            }
        }
    }

    fun resetUiState() {
        _uiState.value = AuthUiState.None
    }
}