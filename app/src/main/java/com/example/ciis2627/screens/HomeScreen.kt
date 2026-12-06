package com.example.joyrun.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.joyrun.ui.theme.JoyrunTheme
import com.example.test.account_circle
import com.example.test.add
import com.example.test.location_on
import com.example.test.settings


@Composable
fun HomeScreen(modifier: Modifier = Modifier) {
    val layoutDirection = LocalLayoutDirection.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item { Greeting(modifier = modifier, name = "Niklas")}
        item { WeeklyProgressCard(distanceKm = 10.0f, goalKm = 30.0f, runCount = 1)}
        item { FriendsSection(friends = listOf(
            Friend(1, "Maya", isOnline = true),
            Friend(2, "James", isOnline = true),
            Friend(3, "Sophie"),
            Friend(4, "Leo"),
            Friend(5, "Nina"),
            Friend(6, "Alex"),
        ),
            onAddFriendClick = {},
            onFriendClick = {},
            modifier = Modifier.padding(vertical = 16.dp),) }
        item { UpcomingRuns()}
    }
}


@Composable
fun Greeting (modifier: Modifier = Modifier, name: String) {
    Text(
        modifier = modifier,
        text = "Hello $name!",
//        fontSize = 20.sp,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface
    )

}

@Composable
fun WeeklyProgressCard (
    distanceKm: Float,
    goalKm: Float,
    runCount: Int,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondary,
            contentColor = MaterialTheme.colorScheme.onSecondary
        )
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "Your week",
                style = MaterialTheme.typography.titleLarge
            )

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = distanceKm.toString(),
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "/ ${goalKm.toInt()} km",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
            }

            Spacer(Modifier.height(12.dp))

            LinearProgressIndicator(
                progress = { (distanceKm / goalKm).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                strokeCap = StrokeCap.Round
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "$runCount runs this week",
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}


/*
Floating Action Button (FAB) to start new run
 */
@Composable
fun UpcomingRuns (modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,

        ) {
        Text(
            modifier = modifier,
            text = "Upcoming Runs",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        //replace with lazyColumns and real data later
        Column(
            modifier = modifier
        ) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE8EDDF)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.LightGray))
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("Maya", style = MaterialTheme.typography.titleMedium)
                            Text("10 minutes ago", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Icon(location_on, contentDescription = null)
                        Box(Modifier
                            .weight(1f)
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.LightGray))
                        Spacer(Modifier.width(12.dp))
                        Button(onClick = { }) { Text("Ask to join") }
                    }
                }
            }
        }
    }
}


/*
Friends section
 */
data class Friend(
    val id: Int,
    val name: String,
    val isOnline: Boolean = false,
    val icon: ImageVector = account_circle
    // Add an avatar URL here and load it with Coil's AsyncImage if needed
)

@Composable
fun FriendsSection(
    friends: List<Friend>,
    onAddFriendClick: () -> Unit,
    onFriendClick: (Friend) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        // Header: title + add-friend icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 0.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Friends",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = onAddFriendClick) {
                Icon(
                    imageVector = account_circle,
                    contentDescription = "Add friend",
                )
            }
        }

        // Horizontally scrolling list
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(items = friends, key = { it.id }) { friend ->
                FriendItem(friend = friend, onClick = { onFriendClick(friend) })
            }
        }
    }
}

@Composable
private fun FriendItem(
    friend: Friend,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.width(64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(64.dp)) {
            // Avatar placeholder (replace with AsyncImage for real photos)
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(CircleShape)
//                    .background(Color(0xFFD9D9D9))
                    .clickable(onClick = onClick)
            ) {
                Icon(
                    modifier = modifier.matchParentSize(),
                    imageVector = friend.icon,
                    contentDescription = "Avatar of ${friend.name}"
                )
            }

            // Online indicator
            if (friend.isOnline) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(2.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF4CAF50))
                ) {

                }
            }
        }

        Text(
            text = friend.name,
            modifier = Modifier.padding(top = 6.dp),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun FriendsSectionPreview() {
    MaterialTheme {
        FriendsSection(
            friends = listOf(
                Friend(1, "Maya", isOnline = true),
                Friend(2, "James", isOnline = true),
                Friend(3, "Sophie"),
                Friend(4, "Leo"),
                Friend(5, "Nina"),
                Friend(6, "Alex"),
            ),
            onAddFriendClick = {},
            onFriendClick = {},
            modifier = Modifier.padding(vertical = 16.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
fun HomeScreenPreview() {
    JoyrunTheme {
        HomeScreen()
    }

}