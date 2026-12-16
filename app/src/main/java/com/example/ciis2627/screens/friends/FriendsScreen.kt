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
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ciis2627.icons.account_circle
import com.example.ciis2627.screens.BottomBar
import com.example.ciis2627.screens.DESTINATIONS
import com.example.ciis2627.screens.friends.data.FakeFriendsRepository
import com.example.ciis2627.screens.friends.data.FirestoreFriendsRepository
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.screens.friends.data.Friendships
import com.example.ciis2627.theme.JoyRunTextButton
import com.example.ciis2627.theme.JoyRunTheme

/**
 * Friends tab, backed by Firestore (`friendships` collection). This is the one place that picks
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
    val busyIds by viewModel.busyIds.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()

    var showAddDialog by remember { mutableStateOf(false) }
    var friendToRemove by remember { mutableStateOf<Friend?>(null) }

    FriendsContent(
        state = state,
        onRetry = viewModel::retry,
        onFriendClick = onFriendClick,
        onAddFriendClick = { showAddDialog = true },
        onRemoveFriendClick = { friendToRemove = it },
        onAcceptRequest = viewModel::acceptRequest,
        onDeleteRequest = viewModel::removeFriendship,
        busyIds = busyIds,
        modifier = modifier,
    )

    if (showAddDialog) {
        AddFriendDialog(
            state = addState,
            friendships = (state as? FriendsUiState.Success)?.friendships ?: Friendships(),
            busyIds = busyIds,
            onQueryChange = viewModel::onSearchQueryChange,
            onAdd = viewModel::sendRequest,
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
                JoyRunTextButton("Remove", onClick = {
                    viewModel.removeFriendship(friend)
                    friendToRemove = null
                })
            },
            dismissButton = {
                JoyRunTextButton("Cancel", onClick = { friendToRemove = null })
            },
        )
    }

    actionError?.let { message ->
        AlertDialog(
            onDismissRequest = viewModel::dismissActionError,
            title = { Text("Something went wrong") },
            text = { Text(message) },
            confirmButton = {
                JoyRunTextButton("OK", onClick = viewModel::dismissActionError)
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
    onAcceptRequest: (Friend) -> Unit = {},
    onDeleteRequest: (Friend) -> Unit = {},
    busyIds: Set<String> = emptySet(),
    initialTab: FriendsTab = FriendsTab.Friends,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            FriendsUiState.Loading -> CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.secondary,
            )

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

            is FriendsUiState.Success -> FriendsTabs(
                friendships = state.friendships,
                busyIds = busyIds,
                onFriendClick = onFriendClick,
                onAddFriendClick = onAddFriendClick,
                onRemoveFriendClick = onRemoveFriendClick,
                onAcceptRequest = onAcceptRequest,
                onDeleteRequest = onDeleteRequest,
                initialTab = initialTab,
            )
        }
    }
}

/** Subtabs of the friends screen. */
enum class FriendsTab { Friends, Requests }

@Composable
private fun FriendsTabs(
    friendships: Friendships,
    busyIds: Set<String>,
    onFriendClick: (Friend) -> Unit,
    onAddFriendClick: () -> Unit,
    onRemoveFriendClick: (Friend) -> Unit,
    onAcceptRequest: (Friend) -> Unit,
    onDeleteRequest: (Friend) -> Unit,
    initialTab: FriendsTab,
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }

    Column(Modifier.fillMaxSize()) {
        // The default tab color is primary: lime, unreadable on this background.
        PrimaryTabRow(
            selectedTabIndex = selectedTab.ordinal,
            contentColor = MaterialTheme.colorScheme.secondary,
            indicator = {
                TabRowDefaults.PrimaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(
                        selectedTab.ordinal,
                        matchContentSize = true,
                    ),
                    width = Dp.Unspecified,
                    color = MaterialTheme.colorScheme.secondary,
                )
            },
        ) {
            FriendsTab.entries.forEach { tab ->
                val incomingCount = friendships.incoming.size
                val label = when (tab) {
                    FriendsTab.Friends -> "Friends"
                    // Only received requests are counted: those are waiting for the user.
                    FriendsTab.Requests ->
                        if (incomingCount > 0) "Requests ($incomingCount)" else "Requests"
                }
                Tab(
                    selected = tab == selectedTab,
                    onClick = { selectedTab = tab },
                    text = { Text(label) },
                )
            }
        }
        when (selectedTab) {
            FriendsTab.Friends ->
                if (friendships.friends.isEmpty()) {
                    EmptyMessage("No friends yet") {
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onAddFriendClick) { Text("Add friend") }
                    }
                } else {
                    FriendsList(
                        friends = friendships.friends,
                        busyIds = busyIds,
                        onFriendClick = onFriendClick,
                        onAddFriendClick = onAddFriendClick,
                        onRemoveFriendClick = onRemoveFriendClick,
                    )
                }

            FriendsTab.Requests ->
                if (friendships.incoming.isEmpty() && friendships.outgoing.isEmpty()) {
                    EmptyMessage("No pending requests")
                } else {
                    RequestsList(
                        incoming = friendships.incoming,
                        outgoing = friendships.outgoing,
                        busyIds = busyIds,
                        onAcceptRequest = onAcceptRequest,
                        onDeleteRequest = onDeleteRequest,
                    )
                }
        }
    }
}

@Composable
private fun EmptyMessage(text: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        action()
    }
}

@Composable
private fun FriendsList(
    friends: List<Friend>,
    busyIds: Set<String>,
    onFriendClick: (Friend) -> Unit,
    onAddFriendClick: () -> Unit,
    onRemoveFriendClick: (Friend) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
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
                JoyRunTextButton("Add friend", onClick = onAddFriendClick)
            }
        }
        items(friends, key = { it.id }) { friend ->
            FriendRow(
                friend = friend,
                onClick = { onFriendClick(friend) },
                trailing = {
                    JoyRunTextButton(
                        text = "Remove",
                        onClick = { onRemoveFriendClick(friend) },
                        enabled = friend.id !in busyIds,
                    )
                },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun RequestsList(
    incoming: List<Friend>,
    outgoing: List<Friend>,
    busyIds: Set<String>,
    onAcceptRequest: (Friend) -> Unit,
    onDeleteRequest: (Friend) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        if (incoming.isNotEmpty()) {
            item { SectionTitle("Received (${incoming.size})") }
            items(incoming, key = { it.id }) { user ->
                FriendRow(
                    friend = user,
                    onClick = null,
                    trailing = {
                        val enabled = user.id !in busyIds
                        JoyRunTextButton(
                            text = "Decline",
                            onClick = { onDeleteRequest(user) },
                            enabled = enabled,
                        )
                        Button(onClick = { onAcceptRequest(user) }, enabled = enabled) {
                            Text("Accept")
                        }
                    },
                )
                HorizontalDivider()
            }
        }
        if (outgoing.isNotEmpty()) {
            item { SectionTitle("Sent (${outgoing.size})") }
            items(outgoing, key = { it.id }) { user ->
                FriendRow(
                    friend = user,
                    onClick = null,
                    trailing = {
                        JoyRunTextButton(
                            text = "Cancel",
                            onClick = { onDeleteRequest(user) },
                            enabled = user.id !in busyIds,
                        )
                    },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(vertical = 16.dp),
    )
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
    friendships: Friendships,
    busyIds: Set<String>,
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        focusedLabelColor = MaterialTheme.colorScheme.secondary,
                        cursorColor = MaterialTheme.colorScheme.secondary,
                    ),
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
                            CircularProgressIndicator(
                modifier = Modifier.align(Alignment.Center),
                color = MaterialTheme.colorScheme.secondary,
            )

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
                                        val isFriend = friendships.friends.any { it.id == user.id }
                                        val isRequested = friendships.outgoing.any { it.id == user.id }
                                        val isIncoming = friendships.incoming.any { it.id == user.id }
                                        JoyRunTextButton(
                                            text = when {
                                                isFriend -> "Friends"
                                                isRequested -> "Requested"
                                                isIncoming -> "Accept"
                                                else -> "Add"
                                            },
                                            onClick = { onAdd(user) },
                                            enabled = !isFriend && !isRequested && user.id !in busyIds,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            JoyRunTextButton("Done", onClick = onDismiss)
        },
    )
}

/** Shows [content] like MainScreen does: app background and navigation bar with Friends selected. */
@Composable
private fun PreviewTheme(content: @Composable () -> Unit) {
    val navController = rememberNavController()
    JoyRunTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            bottomBar = { BottomBar(navController = navController) },
        ) { innerPadding ->
            // The navigation bar reads the selected item from the current destination.
            NavHost(
                navController = navController,
                startDestination = DESTINATIONS.FRIENDS.route,
                modifier = Modifier.padding(innerPadding),
            ) {
                composable(DESTINATIONS.FRIENDS.route) { content() }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun FriendsListPreview() {
    PreviewTheme {
        FriendsContent(
            state = FriendsUiState.Success(FakeFriendsRepository.sampleFriendships()),
            onRetry = {},
            onFriendClick = {},
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FriendRequestsPreview() {
    PreviewTheme {
        FriendsContent(
            state = FriendsUiState.Success(FakeFriendsRepository.sampleFriendships()),
            onRetry = {},
            onFriendClick = {},
            modifier = Modifier.padding(horizontal = 16.dp),
            initialTab = FriendsTab.Requests,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FriendsLoadingPreview() {
    PreviewTheme { FriendsContent(FriendsUiState.Loading, onRetry = {}, onFriendClick = {}) }
}

@Preview(showBackground = true)
@Composable
private fun FriendsEmptyPreview() {
    PreviewTheme { FriendsContent(FriendsUiState.Success(Friendships()), onRetry = {}, onFriendClick = {}) }
}

@Preview(showBackground = true)
@Composable
private fun FriendsErrorPreview() {
    PreviewTheme {
        FriendsContent(FriendsUiState.Error("Could not load friends"), onRetry = {}, onFriendClick = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun AddFriendDialogPreview() {
    JoyRunTheme {
        AddFriendDialog(
            state = AddFriendUiState(query = "l", results = FakeFriendsRepository.sampleStrangers()),
            friendships = FakeFriendsRepository.sampleFriendships(),
            busyIds = emptySet(),
            onQueryChange = {},
            onAdd = {},
            onDismiss = {},
        )
    }
}
