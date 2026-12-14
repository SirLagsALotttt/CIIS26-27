package com.example.ciis2627.screens.friends

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ciis2627.icons.account_circle
import com.example.ciis2627.screens.friends.data.FakeFriendsRepository
import com.example.ciis2627.screens.friends.data.FirestoreFriendsRepository
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.theme.JoyRunTheme

/**
 * Friends tab, backed by Firestore (`users/{userId}/friends`). This is the one place that picks
 * the data source; previews use [FakeFriendsRepository].
 */
@Composable
fun FriendsScreen(
    userId: String,
    modifier: Modifier = Modifier,
    viewModel: FriendsViewModel = viewModel(
        // Keyed by user so a different account never sees the previous user's list.
        key = "friends_$userId",
        factory = FriendsViewModel.factory(FirestoreFriendsRepository(), userId),
    ),
    onFriendClick: (Friend) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val addState by viewModel.addState.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var friendToRemove by remember { mutableStateOf<Friend?>(null) }

    FriendsContent(
        state = state,
        onRetry = viewModel::retry,
        onFriendClick = onFriendClick,
        onAddFriendClick = { showAddDialog = true },
        onRemoveFriendClick = { friendToRemove = it },
        modifier = modifier,
    )

    if (showAddDialog) {
        AddFriendDialog(
            state = addState,
            onQueryChange = viewModel::onSearchQueryChange,
            onAdd = viewModel::addFriend,
            onDismiss = {
                showAddDialog = false
                viewModel.clearSearch()
            },
        )
    }

    friendToRemove?.let { friend ->
        AlertDialog(
            onDismissRequest = { friendToRemove = null },
            title = { Text("Remove friend") },
            text = { Text("Remove ${friend.name} from your friends?") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.removeFriend(friend)
                    friendToRemove = null
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { friendToRemove = null }) { Text("Cancel") }
            },
        )
    }

    actionError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissActionError,
            title = { Text("Something went wrong") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = viewModel::dismissActionError) { Text("OK") }
            },
        )
    }
}

@Composable
fun FriendsContent(
    state: FriendsUiState,
    onRetry: () -> Unit,
    onFriendClick: (Friend) -> Unit,
    modifier: Modifier = Modifier,
    onAddFriendClick: () -> Unit = {},
    onRemoveFriendClick: (Friend) -> Unit = {},
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            FriendsUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))

            is FriendsUiState.Error -> Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = onRetry) { Text("Retry") }
            }

            is FriendsUiState.Success ->
                if (state.friends.isEmpty()) {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "No friends yet",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onAddFriendClick) { Text("Add friend") }
                    }
                } else {
                    FriendsList(state.friends, onFriendClick, onAddFriendClick, onRemoveFriendClick)
                }
        }
    }
}

@Composable
private fun FriendsList(
    friends: List<Friend>,
    onFriendClick: (Friend) -> Unit,
    onAddFriendClick: () -> Unit,
    onRemoveFriendClick: (Friend) -> Unit,
) {
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Friends (${friends.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onAddFriendClick) { Text("Add friend") }
            }
        }
        items(friends, key = { it.id }) { friend ->
            FriendRow(
                friend = friend,
                onClick = { onFriendClick(friend) },
                trailing = {
                    TextButton(onClick = { onRemoveFriendClick(friend) }) { Text("Remove") }
                },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun FriendRow(
    friend: Friend,
    onClick: (() -> Unit)?,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(modifier = Modifier.size(48.dp)) {
            // Placeholder avatar.
            Icon(
                imageVector = account_circle,
                contentDescription = "Avatar of ${friend.name}",
                modifier = Modifier.matchParentSize(),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = friend.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

@Composable
private fun AddFriendDialog(
    state: AddFriendUiState,
    onQueryChange: (String) -> Unit,
    onAdd: (Friend) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add friend") },
        text = {
            Column {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    label = { Text("Search by name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 320.dp),
                ) {
                    when {
                        state.searching ->
                            CircularProgressIndicator(Modifier.align(Alignment.Center))

                        state.query.isNotBlank() && state.results.isEmpty() ->
                            Text(
                                text = "No users found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.Center),
                            )

                        else -> LazyColumn {
                            items(state.results, key = { it.id }) { user ->
                                FriendRow(
                                    friend = user,
                                    onClick = null,
                                    trailing = {
                                        TextButton(
                                            onClick = { onAdd(user) },
                                            enabled = user.id !in state.adding,
                                        ) { Text("Add") }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Preview(showBackground = true)
@Composable
private fun FriendsListPreview() {
    JoyRunTheme {
        FriendsContent(
            state = FriendsUiState.Success(FakeFriendsRepository.sampleFriends()),
            onRetry = {},
            onFriendClick = {},
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FriendsLoadingPreview() {
    JoyRunTheme { FriendsContent(FriendsUiState.Loading, onRetry = {}, onFriendClick = {}) }
}

@Preview(showBackground = true)
@Composable
private fun FriendsEmptyPreview() {
    JoyRunTheme { FriendsContent(FriendsUiState.Success(emptyList()), onRetry = {}, onFriendClick = {}) }
}

@Preview(showBackground = true)
@Composable
private fun FriendsErrorPreview() {
    JoyRunTheme {
        FriendsContent(FriendsUiState.Error("Could not load friends"), onRetry = {}, onFriendClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun AddFriendDialogPreview() {
    JoyRunTheme {
        AddFriendDialog(
            state = AddFriendUiState(query = "l", results = FakeFriendsRepository.sampleStrangers()),
            onQueryChange = {},
            onAdd = {},
            onDismiss = {},
        )
    }
}
