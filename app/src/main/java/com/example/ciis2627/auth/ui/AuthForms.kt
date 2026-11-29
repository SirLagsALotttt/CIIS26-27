package com.example.ciis2627.auth.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.ciis2627.R
import com.example.ciis2627.auth.AuthUiState
import com.example.ciis2627.ui.theme.JoyRunTheme

@Composable
internal fun SignInScreen(
    state: AuthUiState,
    email: String,
    onEmailChange: (String) -> Unit,
    onSignIn: (String, String) -> Unit,
    onForgotPassword: () -> Unit,
    onSignUp: () -> Unit
) {
    var password by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        onSignIn(email, password)
    }

    AuthFormLayout {
        FormHeading(R.string.auth_sign_in_title, R.string.auth_sign_in_description)
        EmailField(email, onEmailChange, state)
        Spacer(Modifier.height(16.dp))
        JoyRunField(
            label = stringResource(R.string.auth_password),
            placeholder = stringResource(R.string.auth_password_hint),
            value = password,
            onValueChange = { password = it },
            enabled = !state.loading,
            error = state.errors.password,
            keyboardType = KeyboardType.Password,
            onDone = submit
        )
        TextButton(
            onClick = onForgotPassword,
            enabled = !state.loading,
            modifier = Modifier.align(androidx.compose.ui.Alignment.End)
        ) {
            Text(stringResource(R.string.auth_forgot_link))
        }
        FormError(state.message)
        JoyRunButton(stringResource(R.string.auth_sign_in), submit, loading = state.loading)
        TextButton(onClick = onSignUp, enabled = !state.loading) {
            Text(stringResource(R.string.auth_sign_up_link))
        }
    }
}

@Composable
internal fun SignUpScreen(
    state: AuthUiState,
    onRegister: (String, String, String, String) -> Unit,
    onBack: () -> Unit
) {
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        onRegister(name, email, password, confirmation)
    }

    AuthFormLayout {
        FormHeading(R.string.auth_sign_up_title, R.string.auth_sign_up_description)
        JoyRunField(
            label = stringResource(R.string.auth_name),
            placeholder = stringResource(R.string.auth_name_hint),
            value = name,
            onValueChange = { name = it },
            enabled = !state.loading,
            error = state.errors.name
        )
        Spacer(Modifier.height(16.dp))
        EmailField(email, { email = it }, state)
        Spacer(Modifier.height(16.dp))
        JoyRunField(
            label = stringResource(R.string.auth_password),
            placeholder = stringResource(R.string.auth_new_password_hint),
            value = password,
            onValueChange = { password = it },
            enabled = !state.loading,
            error = state.errors.password,
            keyboardType = KeyboardType.Password
        )
        Spacer(Modifier.height(16.dp))
        JoyRunField(
            label = stringResource(R.string.auth_confirm_password),
            placeholder = stringResource(R.string.auth_confirm_password_hint),
            value = confirmation,
            onValueChange = { confirmation = it },
            enabled = !state.loading,
            error = state.errors.confirmation,
            keyboardType = KeyboardType.Password,
            onDone = submit
        )
        Spacer(Modifier.height(24.dp))
        FormError(state.message)
        JoyRunButton(stringResource(R.string.auth_create_account), submit, loading = state.loading)
        TextButton(onClick = onBack, enabled = !state.loading) {
            Text(stringResource(R.string.auth_back_sign_in))
        }
    }
}

@Composable
internal fun ForgotPasswordScreen(
    state: AuthUiState,
    initialEmail: String,
    onReset: (String) -> Unit,
    onBack: () -> Unit
) {
    var email by rememberSaveable { mutableStateOf(initialEmail) }
    val focusManager = LocalFocusManager.current
    val submit = {
        focusManager.clearFocus()
        onReset(email)
    }

    AuthFormLayout {
        FormHeading(R.string.auth_reset_title, R.string.auth_reset_description)
        EmailField(email, { email = it }, state, onDone = submit)
        Spacer(Modifier.height(24.dp))
        FormError(state.message)
        if (state.resetRequested) {
            AuthMessage(R.string.auth_reset_success, isError = false)
            Spacer(Modifier.height(12.dp))
        }
        JoyRunButton(stringResource(R.string.auth_reset_password), submit, loading = state.loading)
        TextButton(onClick = onBack, enabled = !state.loading) {
            Text(stringResource(R.string.auth_back_sign_in))
        }
    }
}

@Composable
private fun FormHeading(title: Int, description: Int) {
    Text(
        text = stringResource(title),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() }
    )
    Spacer(Modifier.height(12.dp))
    Text(
        text = stringResource(description),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyLarge
    )
    Spacer(Modifier.height(32.dp))
}

@Composable
private fun EmailField(
    email: String,
    onEmailChange: (String) -> Unit,
    state: AuthUiState,
    onDone: (() -> Unit)? = null
) {
    JoyRunField(
        label = stringResource(R.string.auth_email),
        placeholder = stringResource(R.string.auth_email_hint),
        value = email,
        onValueChange = onEmailChange,
        enabled = !state.loading,
        error = state.errors.email,
        keyboardType = KeyboardType.Email,
        onDone = onDone
    )
}

@Composable
private fun FormError(message: Int?) {
    if (message != null) {
        AuthMessage(message)
        Spacer(Modifier.height(12.dp))
    }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun SignInPreview() {
    JoyRunTheme { SignInScreen(AuthUiState(), "", {}, { _, _ -> }, {}, {}) }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun SignUpPreview() {
    JoyRunTheme { SignUpScreen(AuthUiState(), { _, _, _, _ -> }, {}) }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun ForgotPasswordPreview() {
    JoyRunTheme { ForgotPasswordScreen(AuthUiState(resetRequested = true), "alex@example.com", {}, {}) }
}
