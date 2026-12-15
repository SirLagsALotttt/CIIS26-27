
package com.example.ciis2627.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ciis2627.data.users.UserProfile
import com.example.ciis2627.data.users.UserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.BorderStroke

private val ProfileGreen = Color(0xFF234B35)
@Composable
fun ProfileScreen(
    userId: String,
    onLogout: () -> Unit = {},
    authLoading: Boolean = false
) {
    val repository = remember { UserRepository() }
    val scope = rememberCoroutineScope()

    var profile by remember(userId) {
        mutableStateOf<UserProfile?>(null)
    }

    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(message) {
        if (message == "Profile saved successfully.") {
            delay(3000)
            message = ""
        }
    }

    LaunchedEffect(userId) {
        loading = true

        try {
            profile = repository.getProfile(userId)

            if (profile == null) {
                message = "Profile not found."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "Could not load profile."
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val currentProfile = profile

        if (loading) {
            CircularProgressIndicator()
        } else if (currentProfile != null) {

            if (!editing) {
                ProfileAvatar(currentProfile.displayName)
            }
            if (editing) {
                EditProfileForm(
                    profile = currentProfile,
                    saving = saving,
                    onCancel = {
                        editing = false
                        message = ""
                    },
                    onSave = { updatedProfile ->
                        scope.launch {
                            saving = true
                            message = ""

                            try {
                                repository.updateProfile(updatedProfile)
                                profile = updatedProfile
                                editing = false
                                message = "Profile saved successfully."
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = "Could not save profile."
                            } finally {
                                saving = false
                            }

                        }
                    }
                )
            } else {
                Text(
                    text = currentProfile.displayName,
                    style = MaterialTheme.typography.headlineMedium
                )

                Text(
                    text = currentProfile.bio.ifBlank {
                        "No bio yet"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                OutlinedButton(
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = ProfileGreen
                    ),
                    border = BorderStroke(1.dp, ProfileGreen),
                    onClick = {
                        editing = true
                        message = ""
                    }
                ) {
                    Text("Edit profile")
                }

                Spacer(Modifier.height(12.dp))

                Text(
                    text = "Running preferences",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp)) {

                        PreferenceRow(
                            "Weekly goal",
                            if (currentProfile.weeklyGoalKm > 0)
                                "${currentProfile.weeklyGoalKm} km"
                            else "Not set"
                        )

                        HorizontalDivider()

                        PreferenceRow(
                            "Estimated running pace",
                            formatPace(
                                currentProfile.estimatedPaceSecondsPerKm
                            )
                        )

                        HorizontalDivider()

                        PreferenceRow(
                            "Running level",
                            currentProfile.runningLevel.ifBlank {
                                "Not set"
                            }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
            }
        }

        if (message.isNotBlank()) {
            Text(
                text = message,
                textAlign = TextAlign.Center
            )
        }

        if (!editing) {
            OutlinedButton(
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ProfileGreen
                ),
                border = BorderStroke(1.dp, ProfileGreen),
                onClick = onLogout,
                enabled = !authLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Log out")
            }
        }
    }
}

@Composable
private fun ProfileAvatar(name: String) {
    val initials = name.trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") {
            it.first().uppercase()
        }
        .ifBlank { "?" }

    Box(
        modifier = Modifier
            .size(80.dp)
            .background(
                MaterialTheme.colorScheme.primaryContainer,
                CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun PreferenceRow(
    label: String,
    value: String
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

@Composable
private fun EditProfileForm(
    profile: UserProfile,
    saving: Boolean,
    onCancel: () -> Unit,
    onSave: (UserProfile) -> Unit

) {
    var name by remember { mutableStateOf(profile.displayName) }
    var bio by remember { mutableStateOf(profile.bio) }

    var goal by remember {
        mutableStateOf(profile.weeklyGoalKm.toString())
    }

    var level by remember {
        mutableStateOf(profile.runningLevel)
    }

    val paceOptions = listOf(
        0 to "I don't know yet",
        510 to "Relaxed - 8 to 9 min/km",
        450 to "Easy - 7 to 8 min/km",
        390 to "Moderate - 6 to 7 min/km",
        330 to "Fast - 5 to 6 min/km",
        270 to "Very fast - under 5 min/km",
        -1 to "Enter my own pace"
    )

    var pace by remember {
        mutableStateOf(
            if (paceOptions.any {
                    it.first == profile.estimatedPaceSecondsPerKm
                })
                profile.estimatedPaceSecondsPerKm
            else -1
        )
    }

    var minutes by remember {
        mutableStateOf(
            (profile.estimatedPaceSecondsPerKm / 60).toString()
        )
    }

    var seconds by remember {
        mutableStateOf(
            (profile.estimatedPaceSecondsPerKm % 60).toString()
        )
    }

    var error by remember { mutableStateOf("") }

    Text(
        "Edit profile",
        style = MaterialTheme.typography.headlineMedium
    )

    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Display name") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !saving,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ProfileGreen,
            focusedLabelColor = ProfileGreen,
            cursorColor = ProfileGreen
        ),
    )

    OutlinedTextField(
        value = bio,
        onValueChange = { bio = it },
        label = { Text("Bio") },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2,
        enabled = !saving,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ProfileGreen,
            focusedLabelColor = ProfileGreen,
            cursorColor = ProfileGreen
        )
    )

    Text(
        "Running preferences",
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.fillMaxWidth()
    )

    OutlinedTextField(
        value = goal,
        onValueChange = { goal = it },
        label = { Text("Weekly goal (km)") },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        enabled = !saving,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ProfileGreen,
            focusedLabelColor = ProfileGreen,
            cursorColor = ProfileGreen
        )
    )

    SelectionMenu(
        label = "Running level",
        selected = level.ifBlank { "Not set" },
        options = listOf(
            "Not set",
            "Beginner",
            "Intermediate",
            "Advanced"
        ),
        enabled = !saving,
        onSelected = {
            level = if (it == "Not set") "" else it
        }
    )

    SelectionMenu(
        label = "Estimated running pace",
        selected = paceOptions.first {
            it.first == pace
        }.second,
        options = paceOptions.map { it.second },
        enabled = !saving,
        onSelected = { selected ->
            pace = paceOptions.first {
                it.second == selected
            }.first
        }
    )

    Text(
        text = "Approximately how long does it take you to run one kilometer?",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    if (pace == -1) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = minutes,
                onValueChange = { minutes = it },
                label = { Text("Minutes") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                enabled = !saving,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ProfileGreen,
                    focusedLabelColor = ProfileGreen,
                    cursorColor = ProfileGreen
                )
            )

            OutlinedTextField(
                value = seconds,
                onValueChange = { seconds = it },
                label = { Text("Seconds") },
                modifier = Modifier.weight(1f),
                singleLine = true,
                enabled = !saving,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ProfileGreen,
                    focusedLabelColor = ProfileGreen,
                    cursorColor = ProfileGreen
                )
            )
        }
    }

    if (error.isNotBlank()) {
        Text(
            text = error,
            color = MaterialTheme.colorScheme.error
        )
    }

    Button(
        modifier = Modifier.fillMaxWidth(),
        enabled = !saving,
        colors = ButtonDefaults.buttonColors(
            containerColor = ProfileGreen,
            contentColor = Color.White
        ),
        onClick = {
            val goalValue =
                goal.replace(',', '.').toDoubleOrNull()

            val minValue = minutes.toIntOrNull()
            val secValue = seconds.toIntOrNull()

            val paceValue = if (pace == -1) {
                if (
                    minValue != null &&
                    secValue != null &&
                    minValue in 0..60 &&
                    secValue in 0..59
                ) {
                    minValue * 60 + secValue
                } else -1
            } else pace

            when {
                name.isBlank() ->
                    error = "Please enter your name."

                name.trim().length > 80 ->
                    error = "Name is too long."

                bio.length > 300 ->
                    error = "Bio must not exceed 300 characters."

                goalValue == null ||
                        !goalValue.isFinite() ||
                        goalValue < 0 ->
                    error = "Please enter a valid weekly goal."

                paceValue < 0 ||
                        (pace == -1 && paceValue == 0) ->
                    error = "Please enter a valid pace."

                else -> {
                    error = ""

                    onSave(
                        profile.copy(
                            displayName = name.trim(),
                            bio = bio.trim(),
                            weeklyGoalKm = goalValue,
                            estimatedPaceSecondsPerKm = paceValue,
                            runningLevel = level
                        )
                    )
                }
            }
        }
    ) {
        Text(if (saving) "Saving..." else "Save changes")
    }

    TextButton(
        onClick = onCancel,
        enabled = !saving,
        colors = ButtonDefaults.textButtonColors(
            contentColor = ProfileGreen
        )
    ) {
        Text("Discard changes")
    }
}

@Composable
private fun SelectionMenu(
    label: String,
    selected: String,
    options: List<String>,
    enabled: Boolean,
    onSelected: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium
        )

        Box {
            OutlinedButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = ProfileGreen
                ),
                border = BorderStroke(1.dp, ProfileGreen)

            ) {
                Text(selected)
                Spacer(Modifier.weight(1f))
                Text("▼")
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            onSelected(option)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

private fun formatPace(pace: Int): String {
    if (pace <= 0) return "Not set"

    val minutes = pace / 60
    val seconds = (pace % 60).toString().padStart(2, '0')

    return "$minutes:$seconds min/km"
}
