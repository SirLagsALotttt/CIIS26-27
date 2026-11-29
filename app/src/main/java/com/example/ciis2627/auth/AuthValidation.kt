package com.example.ciis2627.auth

import android.util.Patterns
import com.example.ciis2627.R

internal data class AuthFieldErrors(
    val name: Int? = null,
    val email: Int? = null,
    val password: Int? = null,
    val confirmation: Int? = null
)

internal object AuthValidation {
    fun email(value: String): Int? = when {
        value.isBlank() -> R.string.auth_error_required
        !Patterns.EMAIL_ADDRESS.matcher(value.trim()).matches() -> R.string.auth_error_email
        else -> null
    }

    fun password(value: String): Int? = when {
        value.isBlank() -> R.string.auth_error_required
        value.length < 8 -> R.string.auth_error_password_length
        else -> null
    }

    fun registration(name: String, email: String, password: String, confirmation: String) =
        AuthFieldErrors(
            name = R.string.auth_error_required.takeIf { name.isBlank() },
            email = email(email),
            password = password(password),
            confirmation = when {
                confirmation.isBlank() -> R.string.auth_error_required
                confirmation != password -> R.string.auth_error_password_match
                else -> null
            }
        )
}
