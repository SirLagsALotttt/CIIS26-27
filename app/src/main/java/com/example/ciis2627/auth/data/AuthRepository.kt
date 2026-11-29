package com.example.ciis2627.auth.data

data class AuthUser(val uid: String, val name: String?, val email: String)

enum class AuthFailure {
    INVALID_CREDENTIALS,
    EMAIL_IN_USE,
    INVALID_EMAIL,
    WEAK_PASSWORD,
    NETWORK,
    RATE_LIMITED,
    PROVIDER_DISABLED,
    SESSION_EXPIRED,
    UNAVAILABLE
}

sealed interface AuthResult<out T> {
    data class Success<T>(val value: T) : AuthResult<T>
    data class Failure(val reason: AuthFailure) : AuthResult<Nothing>
}

interface AuthRepository {
    suspend fun restoreSession(): AuthResult<AuthUser?>
    suspend fun signIn(email: String, password: String): AuthResult<AuthUser>

    /** A successful result with no name indicates the account exists but still needs a name. */
    suspend fun register(name: String, email: String, password: String): AuthResult<AuthUser>
    suspend fun updateDisplayName(name: String): AuthResult<AuthUser>
    suspend fun requestPasswordReset(email: String): AuthResult<Unit>
    suspend fun signOut(): AuthResult<Unit>
}
