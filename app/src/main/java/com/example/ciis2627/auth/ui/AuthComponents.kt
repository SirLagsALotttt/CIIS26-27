package com.example.ciis2627.auth.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ciis2627.R

@Composable
internal fun AuthFormLayout(content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        val availableHeight = maxHeight
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = availableHeight)
                .padding(horizontal = 26.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            content = content
        )
    }
}

@Composable
internal fun JoyRunButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    lime: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = !loading,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (lime) colors.secondaryContainer else colors.primary,
            contentColor = if (lime) colors.onSecondaryContainer else colors.onPrimary
        )
    ) {
        if (loading) {
            val description = stringResource(R.string.auth_loading)
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp).semantics { contentDescription = description },
                strokeWidth = 2.dp,
                color = colors.primary
            )
        } else {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun JoyRunField(
    label: String,
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    error: Int?,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: (() -> Unit)? = null
) {
    val password = keyboardType == KeyboardType.Password
    var visible by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            isError = error != null,
            label = null,
            placeholder = { Text(placeholder, color = colors.onSurfaceVariant) },
            supportingText = error?.let { message ->
                { Text(stringResource(message), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceVariant,
                unfocusedContainerColor = colors.surfaceVariant,
                disabledContainerColor = colors.surfaceVariant,
                errorContainerColor = colors.surfaceVariant,
                unfocusedBorderColor = colors.outlineVariant,
                disabledBorderColor = colors.outlineVariant
            ),
            visualTransformation = if (password && !visible) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = keyboardType,
                imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = onDone?.let { action -> { action() } }),
            trailingIcon = if (password) {
                {
                    val description = stringResource(
                        if (visible) R.string.auth_hide_password else R.string.auth_show_password, label
                    )
                    IconButton(onClick = { visible = !visible }, enabled = enabled) {
                        PasswordEye(visible, description)
                    }
                }
            } else null
        )
    }
}

@Composable
private fun PasswordEye(visible: Boolean, description: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.size(22.dp).semantics { contentDescription = description }) {
        val unit = size.width / 24f
        val eye = Path().apply {
            moveTo(2 * unit, 12 * unit)
            quadraticTo(12 * unit, -1 * unit, 22 * unit, 12 * unit)
            quadraticTo(12 * unit, 25 * unit, 2 * unit, 12 * unit)
            close()
        }
        drawPath(eye, color, style = Stroke(1.6f * unit))
        drawCircle(color, radius = 2.7f * unit, style = Stroke(1.6f * unit))
        if (!visible) {
            drawLine(color, Offset(4 * unit, 4 * unit), Offset(20 * unit, 20 * unit), 1.6f * unit, StrokeCap.Round)
        }
    }
}

@Composable
internal fun AuthMessage(message: Int?, isError: Boolean = true) {
    if (message != null) {
        Text(
            text = stringResource(message),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}
