package com.example.ciis2627.auth.data

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

class FirebaseAuthRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) : AuthRepository {

    override suspend fun restoreSession(): AuthResult<AuthUser?> = firebaseResult {
        // The first callback includes Firebase's locally restored session, if any.
        callbackFlow<AuthUser?> {
            val listener = FirebaseAuth.AuthStateListener { source ->
                trySend(source.currentUser?.toAuthUser())
            }
            auth.addAuthStateListener(listener)
            awaitClose { auth.removeAuthStateListener(listener) }
        }.first()
    }

    override suspend fun signIn(email: String, password: String): AuthResult<AuthUser> =
        firebaseResult {
            val result = auth.signInWithEmailAndPassword(email, password).await()
            checkNotNull(result.user).toAuthUser()
        }

    override suspend fun register(
        name: String,
        email: String,
        password: String
    ): AuthResult<AuthUser> = firebaseResult {
        val result = auth.createUserWithEmailAndPassword(email, password).await()
        val user = checkNotNull(result.user)

        when (val profile = firebaseResult { saveDisplayName(user, name) }) {
            is AuthResult.Success -> profile.value
            // Account creation already succeeded. A missing name keeps recovery available
            // after restart, without asking the user to register a second time.
            is AuthResult.Failure -> user.toAuthUser().copy(name = null)
        }
    }

    override suspend fun updateDisplayName(name: String): AuthResult<AuthUser> {
        val user = auth.currentUser ?: return AuthResult.Failure(AuthFailure.SESSION_EXPIRED)
        return firebaseResult { saveDisplayName(user, name) }
    }

    override suspend fun requestPasswordReset(email: String): AuthResult<Unit> = firebaseResult {
        try {
            auth.sendPasswordResetEmail(email).await()
        } catch (_: FirebaseAuthInvalidUserException) {
            // Keep the same reset confirmation whether or not the address has an account.
        }
        Unit
    }

    override suspend fun signOut(): AuthResult<Unit> = firebaseResult { auth.signOut() }

    private suspend fun saveDisplayName(user: FirebaseUser, name: String): AuthUser {
        val profile = UserProfileChangeRequest.Builder().setDisplayName(name).build()
        user.updateProfile(profile).await()
        return user.toAuthUser().copy(name = name)
    }
}

private fun FirebaseUser.toAuthUser() = AuthUser(
    uid = uid,
    name = displayName?.takeIf { it.isNotBlank() },
    email = email.orEmpty()
)

private suspend fun <T> firebaseResult(request: suspend () -> T): AuthResult<T> {
    return try {
        AuthResult.Success(request())
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        AuthResult.Failure(firebaseFailure(exception))
    }
}

private fun firebaseFailure(error: Exception): AuthFailure = when (error) {
    is FirebaseNetworkException -> AuthFailure.NETWORK
    is FirebaseTooManyRequestsException -> AuthFailure.RATE_LIMITED
    is FirebaseAuthException -> firebaseAuthErrorCode(error.errorCode)
    else -> AuthFailure.UNAVAILABLE
}

internal fun firebaseAuthErrorCode(code: String): AuthFailure = when (code) {
    "ERROR_INVALID_CREDENTIAL", "ERROR_INVALID_LOGIN_CREDENTIALS",
    "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_USER_DISABLED" ->
        AuthFailure.INVALID_CREDENTIALS
    "ERROR_EMAIL_ALREADY_IN_USE", "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
        AuthFailure.EMAIL_IN_USE
    "ERROR_INVALID_EMAIL" -> AuthFailure.INVALID_EMAIL
    "ERROR_WEAK_PASSWORD", "ERROR_PASSWORD_DOES_NOT_MEET_REQUIREMENTS" -> AuthFailure.WEAK_PASSWORD
    "ERROR_NETWORK_REQUEST_FAILED" -> AuthFailure.NETWORK
    "ERROR_TOO_MANY_REQUESTS" -> AuthFailure.RATE_LIMITED
    "ERROR_OPERATION_NOT_ALLOWED" -> AuthFailure.PROVIDER_DISABLED
    "ERROR_USER_TOKEN_EXPIRED", "ERROR_INVALID_USER_TOKEN", "ERROR_REQUIRES_RECENT_LOGIN" ->
        AuthFailure.SESSION_EXPIRED
    else -> AuthFailure.UNAVAILABLE
}
