
package com.example.ciis2627

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.Surface
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.ciis2627.auth.AuthViewModel
import com.example.ciis2627.auth.data.FirebaseAuthRepository
import com.example.ciis2627.auth.ui.AuthFlow
import com.example.ciis2627.screens.MainScreen
import com.example.ciis2627.ui.theme.JoyRunTheme
import com.example.ciis2627.theme.JoyRunTheme as MainScreenTheme

class MainActivity : ComponentActivity() {

    private val authViewModel: AuthViewModel by viewModels {
        viewModelFactory {
            initializer {
                AuthViewModel(FirebaseAuthRepository())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        setContent {
            JoyRunTheme {
                Surface {
                    AuthFlow(authViewModel) { user, loading, error, logout ->
    MainScreenTheme {
        MainScreen(
            userName = user.name.orEmpty(),
            onLogout = logout,
            authLoading = loading
        )
    }
}
                }
            }
        }
    }
}
