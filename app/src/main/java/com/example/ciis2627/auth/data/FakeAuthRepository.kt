package com.example.ciis2627.auth.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.UUID

/** Process-local demo accounts. A production provider owns the actual session and credentials. */
class FakeAuthRepository : AuthRepository {
    private class Account(val user: AuthUser, val salt: ByteArray, val passwordHash: ByteArray)

    private val accounts = mutableMapOf<String, Account>()
    private val lock = Mutex()
    private val random = SecureRandom()
    private var session: AuthUser? = null

    override suspend fun restoreSession(): AuthResult<AuthUser?> =
        lock.withLock { AuthResult.Success(session) }

    override suspend fun signIn(email: String, password: String): AuthResult<AuthUser> {
        delay(450)
        return lock.withLock {
            val account = accounts[email.lowercase(Locale.ROOT)]
            if (account != null && MessageDigest.isEqual(
                    account.passwordHash, hash(password, account.salt)
                )
            ) {
                session = account.user
                AuthResult.Success(account.user)
            } else {
                AuthResult.Failure(AuthFailure.INVALID_CREDENTIALS)
            }
        }
    }

    override suspend fun register(
        name: String,
        email: String,
        password: String
    ): AuthResult<AuthUser> {
        delay(450)
        return lock.withLock {
            val key = email.lowercase(Locale.ROOT)
            if (key in accounts) return@withLock AuthResult.Failure(AuthFailure.EMAIL_IN_USE)

            val user = AuthUser(UUID.randomUUID().toString(), name, email)
            val salt = ByteArray(16).also(random::nextBytes)
            accounts[key] = Account(user, salt, hash(password, salt))
            session = user
            AuthResult.Success(user)
        }
    }

    override suspend fun updateDisplayName(name: String): AuthResult<AuthUser> = lock.withLock {
        val current = session ?: return@withLock AuthResult.Failure(AuthFailure.SESSION_EXPIRED)
        val key = current.email.lowercase(Locale.ROOT)
        val account = accounts.getValue(key)
        val updated = current.copy(name = name)
        accounts[key] = Account(updated, account.salt, account.passwordHash)
        session = updated
        AuthResult.Success(updated)
    }

    override suspend fun requestPasswordReset(email: String): AuthResult<Unit> {
        delay(450)
        // A generic success keeps the response the same for any syntactically valid address.
        return AuthResult.Success(Unit)
    }

    override suspend fun signOut(): AuthResult<Unit> = lock.withLock {
        session = null
        AuthResult.Success(Unit)
    }

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val bytes = password.encodeToByteArray()
        return try {
            MessageDigest.getInstance("SHA-256").apply { update(salt) }.digest(bytes)
        } finally {
            bytes.fill(0)
        }
    }
}
