package com.example.ciis2627.auth.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ciis2627.R
import com.example.ciis2627.auth.data.AuthUser
import com.example.ciis2627.ui.theme.JoyRunTheme

@Composable
internal fun WelcomeScreen(onContinue: () -> Unit) {
    val sky = Color(0xFF5E5543)
    Box(Modifier.fillMaxSize().background(sky)) {
        Image(
            painter = painterResource(R.drawable.joyrun_welcome_runners),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.74f)
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0xFF494334),
                    0.26f to sky,
                    0.54f to Color.Transparent,
                    1f to Color(0x661B160E)
                )
            )
        )
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
            contentAlignment = Alignment.TopCenter
        ) {
            val availableHeight = maxHeight
            Column(
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = availableHeight)
                    .padding(horizontal = 26.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.weight(1f))
                Text(
                    text = stringResource(R.string.joyrun_brand),
                    color = Color.White,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Black,
                    fontSize = 54.sp,
                    lineHeight = 58.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    stringResource(R.string.auth_welcome),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.weight(3f))
                JoyRunButton(stringResource(R.string.auth_lets_go), onContinue)
            }
        }
    }
}

@Composable
internal fun TemporaryHomeScreen(
    user: AuthUser,
    loading: Boolean,
    error: Int?,
    onLogout: () -> Unit,
    onSaveName: ((String) -> Unit)? = null,
    nameError: Int? = null
) {
    AuthFormLayout {
        Text(
            stringResource(R.string.joyrun_brand),
            fontWeight = FontWeight.Black,
            style = MaterialTheme.typography.headlineSmall
        )
        Spacer(Modifier.height(28.dp))
        Text(
            user.name?.let { stringResource(R.string.auth_home_title, it) }
                ?: stringResource(R.string.auth_welcome),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() }
        )
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.auth_home_success), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.auth_home_placeholder),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(24.dp))
        if (error != null) {
            AuthMessage(error)
            Spacer(Modifier.height(12.dp))
        }
        if (onSaveName != null) {
            var name by rememberSaveable(user.uid) { mutableStateOf("") }
            val focusManager = LocalFocusManager.current
            val saveName = {
                focusManager.clearFocus()
                onSaveName(name)
            }
            AuthMessage(R.string.auth_profile_name_pending, isError = false)
            Spacer(Modifier.height(12.dp))
            JoyRunField(
                label = stringResource(R.string.auth_name),
                placeholder = stringResource(R.string.auth_name_hint),
                value = name,
                onValueChange = { name = it },
                enabled = !loading,
                error = nameError,
                onDone = saveName
            )
            Spacer(Modifier.height(16.dp))
            JoyRunButton(stringResource(R.string.auth_save_name), saveName, loading = loading)
            TextButton(onClick = onLogout, enabled = !loading) {
                Text(stringResource(R.string.auth_log_out))
            }
        } else {
            JoyRunButton(stringResource(R.string.auth_log_out), onLogout, loading = loading, lime = true)
        }
    }
}

@Preview(widthDp = 393, heightDp = 852)
@Composable
private fun WelcomePreview() {
    JoyRunTheme { WelcomeScreen {} }
}

@Preview(showBackground = true, widthDp = 393, heightDp = 852)
@Composable
private fun TemporaryHomePreview() {
    JoyRunTheme {
        TemporaryHomeScreen(AuthUser("preview", "Alex", "alex@example.com"), false, null, {})
    }
}
