package ai.antigem.ui.teams

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ai.antigem.data.teams.Member
import ai.antigem.data.teams.MemberLook

/** A member's state as its face's ring shows it (docs/teams/02-runtime.md § Member states). */
enum class FaceState { READY, WORKING, CANT_WORK, PAUSED }

/** The colours a member's face can wear. */
val MEMBER_COLORS = listOf(
    Color(0xFF4F7DF3), Color(0xFFD97757), Color(0xFF10B981), Color(0xFF8B5CF6),
    Color(0xFFEC4899), Color(0xFFF59E0B), Color(0xFF0EA5E9), Color(0xFF64748B)
)

fun memberColor(colorSet: Int): Color = MEMBER_COLORS[Math.floorMod(colorSet, MEMBER_COLORS.size)]

/** A still face: the member's emoji or first letter on its colour. Decoration only for TalkBack. */
@Composable
fun MemberFace(member: Member, size: Dp, state: FaceState = FaceState.READY, modifier: Modifier = Modifier) {
    val ring = when (state) {
        FaceState.WORKING -> MaterialTheme.colorScheme.primary
        FaceState.CANT_WORK -> Color(0xFF9CA3AF)
        FaceState.PAUSED -> Color(0xFF9CA3AF).copy(alpha = 0.5f)
        FaceState.READY -> Color.Transparent
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(memberColor(member.look.colorSet))
            .border(2.dp, ring, CircleShape)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center
    ) {
        FaceArt(member.look, size, member.name)
        if (state == FaceState.CANT_WORK) {
            Box(Modifier.align(Alignment.BottomEnd).size(size / 3.2f).clip(CircleShape).background(Color(0xFFF59E0B)), contentAlignment = Alignment.Center) {
                Text("!", fontSize = (size.value / 5).sp, color = Color.White)
            }
        }
    }
}

@Composable
fun FaceArt(look: MemberLook, size: Dp, name: String) {
    val text = if (look.kind == "emoji" && look.emoji.isNotBlank()) look.emoji else name.take(1).uppercase()
    Text(text, fontSize = (size.value * (if (look.kind == "emoji") 0.5f else 0.45f)).sp, color = Color.White)
}

fun faceStateOf(memberId: String, paused: Boolean, working: Boolean, healthOk: Boolean) = when {
    paused -> FaceState.PAUSED
    working -> FaceState.WORKING
    !healthOk -> FaceState.CANT_WORK
    else -> FaceState.READY
}
