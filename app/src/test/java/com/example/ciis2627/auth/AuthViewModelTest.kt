package com.example.ciis2627.auth

import androidx.lifecycle.viewModelScope
import com.example.ciis2627.R
import com.example.ciis2627.auth.data.AuthFailure
import com.example.ciis2627.auth.data.AuthRepository
import com.example.ciis2627.auth.data.AuthResult
import com.example.ciis2627.auth.data.AuthUser
import com.example.ciis2627.auth.data.FakeAuthRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthViewModelTest {
    @Test
    fun restoredSessionIsShownAndCanBeSignedOut() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = TestRepository()
        val viewModel = AuthViewModel(repository)
        try {
            assertTrue(viewModel.state.value.restoringSession)
            advanceUntilIdle()
            assertEquals(repository.user.uid, viewModel.state.value.user?.uid)
            assertFalse(viewModel.state.value.restoringSession)

            viewModel.signOut()
            advanceUntilIdle()
            assertNull(viewModel.state.value.user)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test
    fun incompleteProfileCanRetryWithoutRecreatingAccount() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository = TestRepository()
        val viewModel = AuthViewModel(repository)
        try {
            advanceUntilIdle()
            assertNull(viewModel.state.value.user?.name)
            viewModel.saveDisplayName(" ")
            assertEquals(R.string.auth_error_required, viewModel.state.value.errors.name)

            viewModel.saveDisplayName("Alex")
            assertTrue(viewModel.state.value.loading)
            viewModel.saveDisplayName("Duplicate")
            advanceUntilIdle()
            assertEquals(1, repository.nameUpdates)
            assertEquals(R.string.auth_error_network, viewModel.state.value.message)
            assertEquals(repository.user, viewModel.state.value.user)

            viewModel.saveDisplayName(" Alex ")
            advanceUntilIdle()
            assertEquals(repository.user.copy(name = "Alex"), viewModel.state.value.user)
            assertNull(viewModel.state.value.message)
        } finally {
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private class TestRepository : AuthRepository by FakeAuthRepository() {
        val user = AuthUser("test-uid", null, "alex@example.com")
        var nameUpdates = 0
            private set

        override suspend fun restoreSession(): AuthResult<AuthUser?> = AuthResult.Success(user)

        override suspend fun updateDisplayName(name: String): AuthResult<AuthUser> {
            nameUpdates++
            delay(100)
            return if (nameUpdates == 1) {
                AuthResult.Failure(AuthFailure.NETWORK)
            } else {
                AuthResult.Success(user.copy(name = name))
            }
        }
    }
}
