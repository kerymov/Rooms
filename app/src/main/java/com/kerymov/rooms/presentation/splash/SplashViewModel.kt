package com.kerymov.rooms.presentation.splash

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kerymov.domain_core.user.UserProvider
import com.kerymov.ui_core.models.UserUi
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed class SplashUiState(open val user: UserUi? = null) {
    data class Authorized(override val user: UserUi) : SplashUiState(user)
    data object Unauthorized : SplashUiState()
    data object None : SplashUiState()
}

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val userProvider: UserProvider
) : ViewModel() {
    var uiState = mutableStateOf<SplashUiState>(SplashUiState.None)
        private set

    init {
        getUser()
    }

    private fun getUser() {
        viewModelScope.launch {
            combine(userProvider.userUid, userProvider.username) { uid, username ->
                uid to username
            }.collect { (uid, username) ->
                uiState.value =
                    if (!uid.isNullOrBlank() && !username.isNullOrBlank()) {
                        SplashUiState.Authorized(
                            UserUi(
                                uid = uid,
                                username = username
                            )
                        )
                    } else {
                        SplashUiState.Unauthorized
                    }
            }
        }
    }
}

val LocalSplashState =
    compositionLocalOf<SplashViewModel> { error("User State Context Not Found!") }