package com.example.ciis2627.auth.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ciis2627.auth.AuthViewModel
import com.example.ciis2627.auth.data.AuthUser
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.example.ciis2627.data.users.UserRepository
import kotlinx.coroutines.CancellationException
import android.util.Log

private enum class AuthRoute { Welcome, SignIn, SignUp, ForgotPassword }

@Composable
internal fun AuthFlow(
    viewModel: AuthViewModel,
    signedInContent: @Composable (AuthUser, Boolean, Int?, () -> Unit) -> Unit =
        { user, loading, error, logout -> TemporaryHomeScreen(user, loading, error, logout) }
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val userRepository = remember { UserRepository() }
    var route by rememberSaveable { mutableStateOf(AuthRoute.Welcome) }
    var signInEmail by rememberSaveable { mutableStateOf("") }

    fun navigate(destination: AuthRoute) {
        if (state.loading) return
        viewModel.clearFeedback()
        route = destination
    }

    val user = state.user
    LaunchedEffect(user?.uid, user?.name) {
        val name = user?.name

        if (user != null && !name.isNullOrBlank()) {
            try {
                userRepository.createProfileIfMissing(
                    uid = user.uid,
                    name = name
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("UserProfile", "Profile creation failed", e)
            }
        }
    }
    BackHandler(enabled = state.loading || (user == null && route != AuthRoute.Welcome)) {
        if (!state.loading) {
            navigate(if (route == AuthRoute.SignIn) AuthRoute.Welcome else AuthRoute.SignIn)
        }
    }

    if (state.restoringSession) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    if (user != null) {
        val logout = {
            signInEmail = user.email
            route = AuthRoute.SignIn
            viewModel.signOut()
        }
        if (user.name == null) {
            TemporaryHomeScreen(
                user = user,
                loading = state.loading,
                error = state.message,
                onLogout = logout,
                onSaveName = viewModel::saveDisplayName,
                nameError = state.errors.name
            )
        } else {
            signedInContent(user, state.loading, state.message, logout)
        }
        return
    }

    when (route) {
        AuthRoute.Welcome -> WelcomeScreen { navigate(AuthRoute.SignIn) }
        AuthRoute.SignIn -> SignInScreen(
            state = state,
            email = signInEmail,
            onEmailChange = { signInEmail = it },
            onSignIn = viewModel::signIn,
            onForgotPassword = { navigate(AuthRoute.ForgotPassword) },
            onSignUp = { navigate(AuthRoute.SignUp) }
        )
        AuthRoute.SignUp -> SignUpScreen(state, viewModel::register) { navigate(AuthRoute.SignIn) }
        AuthRoute.ForgotPassword -> ForgotPasswordScreen(
            state, signInEmail, viewModel::resetPassword
        ) { navigate(AuthRoute.SignIn) }
    }
}
