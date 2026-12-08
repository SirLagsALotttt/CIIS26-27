package com.example.ciis2627.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ciis2627.R
import com.example.ciis2627.auth.data.AuthFailure
import com.example.ciis2627.auth.data.AuthRepository
import com.example.ciis2627.auth.data.AuthResult
import com.example.ciis2627.auth.data.AuthUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class AuthUiState(
    val user: AuthUser? = null,
    val errors: AuthFieldErrors = AuthFieldErrors(),
    val message: Int? = null,
    val loading: Boolean = false,
    val resetRequested: Boolean = false,
    val restoringSession: Boolean = false
)

internal class AuthViewModel(private val repository: AuthRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(AuthUiState())
    val state = mutableState.asStateFlow()

    init {
        mutableState.update { it.copy(restoringSession = true) }
        submit(request = repository::restoreSession, onSuccess = { copy(user = it) })
    }

    fun signIn(email: String, password: String) {
        submit(
            errors = AuthFieldErrors(
                email = AuthValidation.email(email),
                password = R.string.auth_error_required.takeIf { password.isEmpty() }
            ),
            request = { repository.signIn(email.trim(), password) },
            onSuccess = { copy(user = it) }
        )
    }

    fun register(name: String, email: String, password: String, confirmation: String) {
        submit(
            errors = AuthValidation.registration(name, email, password, confirmation),
            request = { repository.register(name.trim(), email.trim(), password) },
            onSuccess = { copy(user = it) }
        )
    }

    fun resetPassword(email: String) {
        submit(
            errors = AuthFieldErrors(email = AuthValidation.email(email)),
            request = { repository.requestPasswordReset(email.trim()) },
            onSuccess = { copy(resetRequested = true) }
        )
    }

    fun saveDisplayName(name: String) {
        if (mutableState.value.user == null) return
        submit(
            errors = AuthFieldErrors(name = R.string.auth_error_required.takeIf { name.isBlank() }),
            request = { repository.updateDisplayName(name.trim()) },
            onSuccess = { copy(user = it) }
        )
    }

    fun signOut() {
        submit(request = repository::signOut, onSuccess = { copy(user = null) })
    }

    fun clearFeedback() {
        mutableState.update { it.copy(errors = AuthFieldErrors(), message = null, resetRequested = false) }
    }

    private fun <T> submit(
        errors: AuthFieldErrors = AuthFieldErrors(),
        request: suspend () -> AuthResult<T>,
        onSuccess: AuthUiState.(T) -> AuthUiState
    ) {
        if (mutableState.value.loading) return
        clearFeedback()
        if (errors != AuthFieldErrors()) {
            mutableState.update { it.copy(errors = errors) }
            return
        }

        mutableState.update { it.copy(loading = true) }
        viewModelScope.launch {
            val result = try {
                request()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                AuthResult.Failure(AuthFailure.UNAVAILABLE)
            }

            mutableState.update { current ->
                val finished = current.copy(loading = false, restoringSession = false)
                when (result) {
                    is AuthResult.Success -> finished.onSuccess(result.value)
                    is AuthResult.Failure -> finished.copy(message = result.reason.message())
                }
            }
        }
    }
}

private fun AuthFailure.message(): Int = when (this) {
    AuthFailure.INVALID_CREDENTIALS -> R.string.auth_error_credentials
    AuthFailure.EMAIL_IN_USE -> R.string.auth_error_duplicate
    AuthFailure.INVALID_EMAIL -> R.string.auth_error_email
    AuthFailure.WEAK_PASSWORD -> R.string.auth_error_password_policy
    AuthFailure.NETWORK -> R.string.auth_error_network
    AuthFailure.RATE_LIMITED -> R.string.auth_error_rate_limited
    AuthFailure.PROVIDER_DISABLED -> R.string.auth_error_provider_disabled
    AuthFailure.SESSION_EXPIRED -> R.string.auth_error_session_expired
    AuthFailure.UNAVAILABLE -> R.string.auth_error_unavailable
}
