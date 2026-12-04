package com.kerymov.ui_onboarding.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kerymov.ui_core.components.BaseTextField
import com.kerymov.ui_core.components.CircularLoadingIndicator
import com.kerymov.ui_core.components.ErrorCard
import com.kerymov.ui_core.components.Logo
import com.kerymov.ui_core.components.PasswordTextField
import com.kerymov.ui_core.theme.RoomsTheme
import com.kerymov.ui_core.theme.SetSystemBarIconColors
import com.kerymov.ui_onboarding.utils.TextFieldHandler
import com.kerymov.ui_onboarding.viewModels.AuthUiState
import com.kerymov.ui_onboarding.viewModels.AuthViewModel

@Composable
fun SignUpScreen(
    onSignUpSuccess: () -> Unit,
    onGoToSignInClick: () -> Unit,
    modifier: Modifier = Modifier,
    authViewModel: AuthViewModel = hiltViewModel()
) {
    SetSystemBarIconColors()

    val uiState by authViewModel.uiState.collectAsState()

    var email by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var repeatedPassword by rememberSaveable { mutableStateOf("") }
    var isPasswordVisible by rememberSaveable { mutableStateOf(false) }
    var isRepeatedPasswordVisible by rememberSaveable { mutableStateOf(false) }

    var errorMessage by remember { mutableStateOf<String?>(null) }

    val invalidFields = remember { mutableStateListOf<Field>() }

    LaunchedEffect(uiState) {
        when (val state = uiState) {
            is AuthUiState.Success -> {
                errorMessage = null

                onSignUpSuccess()
            }
            is AuthUiState.Error -> {
                errorMessage = state.message
                invalidFields.addAll(
                    listOf(Field.EMAIL, Field.USERNAME, Field.PASSWORD, Field.REPEAT_PASSWORD)
                )
            }
            else -> {
                errorMessage = null
            }
        }
    }

    if (uiState is AuthUiState.Loading) {
        CircularLoadingIndicator(
            modifier = Modifier.testTag("loading_indicator")
        )
    }

    val emailTextFieldHandler = TextFieldHandler(
        value = email,
        onValueChange = {
            email = it
            errorMessage = null
            invalidFields.remove(Field.EMAIL)
        }
    )
    val usernameTextFieldHandler = TextFieldHandler(
        value = username,
        onValueChange = {
            username = it
            errorMessage = null
            invalidFields.remove(Field.USERNAME)
        }
    )
    val passwordTextFieldHandler = TextFieldHandler(
        value = password,
        onValueChange = {
            password = it
            errorMessage = null
            invalidFields.remove(Field.PASSWORD)
        },
        isTextVisible = isPasswordVisible,
        onVisibilityChange = { isPasswordVisible = !isPasswordVisible }
    )
    val repeatedPasswordTextFieldHandler = TextFieldHandler(
        value = repeatedPassword,
        onValueChange = {
            repeatedPassword = it
            errorMessage = null
            invalidFields.remove(Field.REPEAT_PASSWORD)
        },
        isTextVisible = isRepeatedPasswordVisible,
        onVisibilityChange = { isRepeatedPasswordVisible = !isRepeatedPasswordVisible }
    )

    val onSignUpClick = {
        invalidFields.clear()

        when {
            email.isBlank() -> {
                invalidFields.add(Field.EMAIL)
                errorMessage = Field.EMAIL.onEmptyErrorMessage
            }
            username.isBlank() -> {
                invalidFields.add(Field.USERNAME)
                errorMessage = Field.USERNAME.onEmptyErrorMessage
            }
            password.isBlank() -> {
                invalidFields.add(Field.PASSWORD)
                errorMessage = Field.PASSWORD.onEmptyErrorMessage
            }
            repeatedPassword.isBlank() -> {
                invalidFields.add(Field.REPEAT_PASSWORD)
                errorMessage = Field.REPEAT_PASSWORD.onEmptyErrorMessage
            }
            password != repeatedPassword -> {
                invalidFields.addAll(listOf(Field.PASSWORD, Field.REPEAT_PASSWORD))
                errorMessage = "Passwords do not match"
            }
        }

        if (errorMessage.isNullOrBlank()) {
            authViewModel.signUp(
                email = email,
                password = password,
                passwordConfirm = repeatedPassword,
                username = username
            )
        }
    }

    SignUpView(
        emailTextFieldHandler = emailTextFieldHandler,
        usernameTextFieldHandler = usernameTextFieldHandler,
        passwordTextFieldHandler = passwordTextFieldHandler,
        repeatedPasswordTextFieldHandler = repeatedPasswordTextFieldHandler,
        onSignUpClick = onSignUpClick,
        onGoToSignInClick = onGoToSignInClick,
        errorMessage = errorMessage,
        invalidFields = invalidFields,
        modifier = modifier,
    )
}

@Composable
private fun SignUpView(
    emailTextFieldHandler: TextFieldHandler,
    usernameTextFieldHandler: TextFieldHandler,
    passwordTextFieldHandler: TextFieldHandler,
    repeatedPasswordTextFieldHandler: TextFieldHandler,
    onSignUpClick: () -> Unit,
    onGoToSignInClick: () -> Unit,
    errorMessage: String?,
    invalidFields: List<Field>,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
            .testTag("sign_up_background"),
        contentAlignment = Alignment.Center
    ) {
        Content(
            emailTextFieldHandler = emailTextFieldHandler,
            usernameTextFieldHandler = usernameTextFieldHandler,
            passwordTextFieldHandler = passwordTextFieldHandler,
            repeatedPasswordTextFieldHandler = repeatedPasswordTextFieldHandler,
            onSignUpClick = onSignUpClick,
            onGoToSignInClick = onGoToSignInClick,
            invalidFields = invalidFields,
            modifier = modifier.imePadding()
        )

        if (!errorMessage.isNullOrBlank()) {
            ErrorCard(
                text = errorMessage,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .testTag("error_card")
            )
        }
    }
}

@Composable
private fun Content(
    emailTextFieldHandler: TextFieldHandler,
    usernameTextFieldHandler: TextFieldHandler,
    passwordTextFieldHandler: TextFieldHandler,
    repeatedPasswordTextFieldHandler: TextFieldHandler,
    onSignUpClick: () -> Unit,
    onGoToSignInClick: () -> Unit,
    invalidFields: List<Field>,
    modifier: Modifier = Modifier,
) = Column(
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .padding(20.dp)
        .verticalScroll(rememberScrollState())
) {
    Logo(Modifier.testTag("logo"))

    Spacer(modifier = Modifier.height(48.dp))

    TextFields(
        emailTextFieldHandler = emailTextFieldHandler,
        usernameTextFieldHandler = usernameTextFieldHandler,
        passwordTextFieldHandler = passwordTextFieldHandler,
        repeatedPasswordTextFieldHandler = repeatedPasswordTextFieldHandler,
        invalidFields = invalidFields
    )

    Spacer(modifier = Modifier.height(36.dp))

    Buttons(
        onSignUpClick = onSignUpClick,
        onGoToSignInClick = onGoToSignInClick
    )
}

@Composable
private fun TextFields(
    emailTextFieldHandler: TextFieldHandler,
    usernameTextFieldHandler: TextFieldHandler,
    passwordTextFieldHandler: TextFieldHandler,
    repeatedPasswordTextFieldHandler: TextFieldHandler,
    invalidFields: List<Field>,
) = Column(
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    BaseTextField(
        value = emailTextFieldHandler.value,
        onValueChange = emailTextFieldHandler.onValueChange,
        placeholderText = Field.EMAIL.placeholder,
        isError = Field.EMAIL in invalidFields,
        imeAction = ImeAction.Next,
        modifier = Modifier
            .testTag("email_field")
            .semantics {
                contentDescription = if (Field.EMAIL in invalidFields) {
                    "Email field with error"
                } else {
                    "Email field"
                }
            }
    )
    BaseTextField(
        value = usernameTextFieldHandler.value,
        onValueChange = usernameTextFieldHandler.onValueChange,
        placeholderText = Field.USERNAME.placeholder,
        isError = Field.USERNAME in invalidFields,
        imeAction = ImeAction.Next,
        modifier = Modifier
            .testTag("username_field")
            .semantics {
                contentDescription = if (Field.USERNAME in invalidFields) {
                    "Username field with error"
                } else {
                    "Username field"
                }
            }
    )
    PasswordTextField(
        value = passwordTextFieldHandler.value,
        onValueChange = passwordTextFieldHandler.onValueChange,
        isValueVisible = passwordTextFieldHandler.isTextVisible,
        onValueVisibilityChange = passwordTextFieldHandler.onVisibilityChange,
        placeholderText = Field.PASSWORD.placeholder,
        isError = Field.PASSWORD in invalidFields,
        imeAction = ImeAction.Next,
        modifier = Modifier
            .testTag("password_field")
            .semantics {
                contentDescription = if (Field.PASSWORD in invalidFields) {
                    "Password field with error"
                } else {
                    "Password field"
                }
            }
    )
    PasswordTextField(
        value = repeatedPasswordTextFieldHandler.value,
        onValueChange = repeatedPasswordTextFieldHandler.onValueChange,
        isValueVisible = repeatedPasswordTextFieldHandler.isTextVisible,
        onValueVisibilityChange = repeatedPasswordTextFieldHandler.onVisibilityChange,
        placeholderText = Field.REPEAT_PASSWORD.placeholder,
        isError = Field.REPEAT_PASSWORD in invalidFields,
        imeAction = ImeAction.Done,
        modifier = Modifier
            .testTag("repeat_password_field")
            .semantics {
                contentDescription = if (Field.REPEAT_PASSWORD in invalidFields) {
                    "Repeat password field with error"
                } else {
                    "Repeat password field"
                }
            }
    )
}

@Composable
private fun Buttons(
    onSignUpClick: () -> Unit,
    onGoToSignInClick: () -> Unit,
) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    TextButton(
        contentPadding = PaddingValues(vertical = 12.dp, horizontal = 48.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        onClick = onSignUpClick,
        modifier = Modifier
            .size(height = 48.dp, width = 184.dp)
            .testTag("sign_up_button")
    ) {
        Text(
            text = "Sign up",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimary
        )
    }
    Spacer(modifier = Modifier.height(12.dp))
    TextButton(
        onClick = onGoToSignInClick,
        modifier = Modifier.testTag("go_to_sign_in_button")
    ) {
        Text(
            text = "Go to sign in",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Preview(name = "Default")
@Composable
private fun SignUpScreenPreview() {
    val emailTextFieldHandler = TextFieldHandler(
        value = "",
        onValueChange = { }
    )
    val usernameTextFieldHandler = TextFieldHandler(
        value = "",
        onValueChange = { }
    )
    val passwordTextFieldHandler = TextFieldHandler(
        value = "",
        onValueChange = { },
        isTextVisible = false,
        onVisibilityChange = { }
    )
    val repeatedPasswordTextFieldHandler = TextFieldHandler(
        value = "",
        onValueChange = { },
        isTextVisible = false,
        onVisibilityChange = { }
    )

    RoomsTheme {
        SignUpView(
            emailTextFieldHandler = emailTextFieldHandler,
            usernameTextFieldHandler = usernameTextFieldHandler,
            passwordTextFieldHandler = passwordTextFieldHandler,
            repeatedPasswordTextFieldHandler = repeatedPasswordTextFieldHandler,
            onSignUpClick = { },
            onGoToSignInClick = { },
            errorMessage = null,
            invalidFields = listOf()
        )
    }
}

@Preview(name = "Error")
@Composable
private fun SignUpScreenErrorPreview() {
    val emailTextFieldHandler = TextFieldHandler(
        value = "user@test.com",
        onValueChange = { }
    )
    val usernameTextFieldHandler = TextFieldHandler(
        value = "username",
        onValueChange = { }
    )
    val passwordTextFieldHandler = TextFieldHandler(
        value = "password",
        onValueChange = { },
        isTextVisible = false,
        onVisibilityChange = { }
    )
    val repeatedPasswordTextFieldHandler = TextFieldHandler(
        value = "password",
        onValueChange = { },
        isTextVisible = false,
        onVisibilityChange = { }
    )

    RoomsTheme {
        SignUpView(
            emailTextFieldHandler = emailTextFieldHandler,
            usernameTextFieldHandler = usernameTextFieldHandler,
            passwordTextFieldHandler = passwordTextFieldHandler,
            repeatedPasswordTextFieldHandler = repeatedPasswordTextFieldHandler,
            onSignUpClick = { },
            onGoToSignInClick = { },
            errorMessage = "User with this email already exists",
            invalidFields = listOf(Field.EMAIL, Field.USERNAME, Field.PASSWORD, Field.REPEAT_PASSWORD)
        )
    }
}