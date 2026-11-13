package dev.twinshot.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val mutated = intent.getBooleanExtra("twinshotMutate", false)
        setContent { ProfileScreen(mutated) }
    }
}

private val Ink = Color(0xFF1B1F3B)
private val Muted = Color(0xFF5E6278)
private val Accent = Color(0xFF5B6CFF)

/** The same screen as examples/ios. See examples/README.md for the spec. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProfileScreen(mutated: Boolean) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F5FA))
            .semantics { testTagsAsResourceId = true },
    ) {
        Column(
            Modifier
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Profile",
                Modifier.testTag("title"),
                color = Ink,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            )
            ProfileCard(mutated)
            Stats(mutated)
            Palette(mutated)
            NotificationsRow()
        }
    }
}

@Composable
private fun ProfileCard(mutated: Boolean) {
    Column(
        Modifier
            .testTag("profile_card")
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(
                Modifier
                    .testTag("avatar")
                    .semantics { role = Role.Image }
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Accent),
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Ada Lovelace", Modifier.testTag("name"), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text("Writes programs for engines that do not exist yet.", Modifier.testTag("bio"), color = Muted, fontSize = 14.sp)
            }
        }
        Box(
            Modifier
                .testTag("follow_button")
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (mutated) Color(0xFF6C63FF) else Accent)
                .clickable(role = Role.Button) {},
            contentAlignment = Alignment.Center,
        ) {
            Text("Follow", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun Stats(mutated: Boolean) {
    Row(
        Modifier.testTag("stats").fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (mutated) 8.dp else 12.dp),
    ) {
        Stat("128", "Posts")
        Stat("4.2k", "Followers")
        Stat("312", "Following")
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(value: String, label: String) {
    Column(
        Modifier
            .testTag("stat")
            .weight(1f)
            .height(76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(value, Modifier.testTag("stat_value"), color = Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(label, Modifier.testTag("stat_label"), color = Muted, fontSize = 13.sp)
    }
}

@Composable
private fun Palette(mutated: Boolean) {
    val colors = listOf(0xFFFF6B6B, 0xFFFFD166, if (mutated) 0xFF2EC4B6 else 0xFF06D6A0, 0xFF118AB2)
    Row(Modifier.testTag("palette"), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        colors.forEach { color ->
            Box(
                Modifier
                    .testTag("chip")
                    .semantics { role = Role.Image }
                    .size(56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(color)),
            )
        }
    }
}

@Composable
private fun NotificationsRow() {
    var checked by remember { mutableStateOf(true) }
    Row(
        Modifier
            .testTag("notifications_row")
            .fillMaxWidth()
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Notifications", Modifier.testTag("notifications_label"), color = Ink, fontSize = 16.sp)
        Spacer(Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = { checked = it },
            modifier = Modifier.testTag("notifications_switch"),
            colors = SwitchDefaults.colors(checkedTrackColor = Accent),
        )
    }
}
