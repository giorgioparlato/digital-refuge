package app.bedtime.ui.blocked

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import app.bedtime.apps.AppCatalog
import app.bedtime.data.Repository
import app.bedtime.data.WorthAnswer
import app.bedtime.ui.components.Text
import app.bedtime.ui.theme.BedtimeTheme
import app.bedtime.ui.theme.Obsidian
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * "Was it worth it?", once you've left a distracting app after a while in it: worth it, or not really,
 * kept with the app and the stretch's length; or skip, with a tap beside it. Off until asked for.
 */
class WorthActivity : ComponentActivity() {
    private var pkg by mutableStateOf<String?>(null)
    private var seconds by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read(intent)
        val repo = Repository.get(this)
        setContent {
            BedtimeTheme {
                val c = Obsidian.colors
                val currentPkg = pkg
                val currentSeconds = seconds
                val label = currentPkg?.let { AppCatalog.label(this, it).lowercase() } ?: "the phone"
                val answer = { worth: Boolean ->
                    lifecycleScope.launch {
                        withContext(NonCancellable) {
                            repo.addWorth(WorthAnswer(LocalDate.now().toEpochDay(), currentPkg, currentSeconds, worth, System.currentTimeMillis()))
                        }
                        finish()
                    }
                    Unit
                }
                Box(
                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable(onClickLabel = "skip") { finish() }.safeDrawingPadding(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(c.bgPrimary)
                            .clickable(enabled = false) {}
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text("${currentSeconds / 60} min on $label", style = MaterialTheme.typography.bodyMedium, color = c.textMuted)
                        Text("Was it worth it?", fontSize = 22.sp, fontWeight = FontWeight.Light, color = c.textNormal)
                        WorthChoice(picked = null, onPick = answer)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        pkg = intent.getStringExtra(EXTRA_APP)
        seconds = intent.getLongExtra(EXTRA_SECONDS, 0L)
    }

    companion object {
        private const val EXTRA_APP = "app"
        private const val EXTRA_SECONDS = "seconds"

        /** About [pkg], left after [seconds] in it. */
        fun intent(context: Context, pkg: String, seconds: Long): Intent =
            Intent(context, WorthActivity::class.java)
                .putExtra(EXTRA_APP, pkg)
                .putExtra(EXTRA_SECONDS, seconds)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** "Worth it" and "not really", side by side and alike, so neither is the one you're meant to tap; [picked] outlined. */
@Composable
internal fun WorthChoice(picked: Boolean?, onPick: (Boolean) -> Unit) {
    val c = Obsidian.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(true to "Worth it", false to "Not really").forEach { (worth, label) ->
            val on = picked == worth
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (on) c.interactive else c.bgSecondary)
                    .border(1.dp, if (on) c.textNormal else Color.Transparent, RoundedCornerShape(50))
                    .clickable(role = Role.RadioButton) { onPick(worth) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontSize = 16.sp, color = c.textNormal)
            }
        }
    }
}
