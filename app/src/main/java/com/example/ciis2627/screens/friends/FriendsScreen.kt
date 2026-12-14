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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.ciis2627.screens.friends.data.Friend
import com.example.ciis2627.theme.JoyRunTheme

/**
 * Friends tab. This is the one place that picks the data source: replace [FakeFriendsRepository]
 * with the Firestore repository once it exists.
 */
@Composable
fun FriendsScreen(
    userId: String,
    modifier: Modifier = Modifier,
    viewModel: FriendsViewModel = viewModel(
        factory = FriendsViewModel.factory(FakeFriendsRepository(), userId)
    ),
    onFriendClick: (Friend) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FriendsContent(
        state = state,
        onRetry = viewModel::retry,
        onFriendClick = onFriendClick,
        modifier = modifier,
    )
}

@Composable
fun FriendsContent(
    state: FriendsUiState,
    onRetry: () -> Unit,
    onFriendClick: (Friend) -> Unit,
    modifier: Modifier = Modifier,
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
                    Text(
                        text = "No friends yet",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else {
                    FriendsList(state.friends, onFriendClick)
                }
        }
    }
}

@Composable
private fun FriendsList(friends: List<Friend>, onFriendClick: (Friend) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
        item {
            Text(
                text = "Friends (${friends.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        items(friends, key = { it.id }) { friend ->
            FriendRow(friend = friend, onClick = { onFriendClick(friend) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun FriendRow(friend: Friend, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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
    }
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
