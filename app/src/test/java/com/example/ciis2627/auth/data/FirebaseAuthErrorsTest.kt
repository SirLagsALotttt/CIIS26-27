package com.example.ciis2627.auth.data

import org.junit.Assert.assertEquals
import org.junit.Test

class FirebaseAuthErrorsTest {
    @Test
    fun credentialFailuresUseOneUserFacingCategory() {
        val codes = listOf(
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_INVALID_LOGIN_CREDENTIALS",
            "ERROR_WRONG_PASSWORD",
            "ERROR_USER_NOT_FOUND"
        )

        codes.forEach { code ->
            assertEquals(AuthFailure.INVALID_CREDENTIALS, firebaseAuthErrorCode(code))
        }
    }

    @Test
    fun actionableFailuresMapToDistinctCategories() {
        assertEquals(AuthFailure.EMAIL_IN_USE, firebaseAuthErrorCode("ERROR_EMAIL_ALREADY_IN_USE"))
        assertEquals(AuthFailure.NETWORK, firebaseAuthErrorCode("ERROR_NETWORK_REQUEST_FAILED"))
        assertEquals(AuthFailure.RATE_LIMITED, firebaseAuthErrorCode("ERROR_TOO_MANY_REQUESTS"))
        assertEquals(AuthFailure.PROVIDER_DISABLED, firebaseAuthErrorCode("ERROR_OPERATION_NOT_ALLOWED"))
        assertEquals(AuthFailure.UNAVAILABLE, firebaseAuthErrorCode("ERROR_INTERNAL_ERROR"))
    }
}
