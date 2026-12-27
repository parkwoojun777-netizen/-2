package app.seethrough.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import app.seethrough.mobile.job.JobState
import app.seethrough.mobile.job.SeparationService
import app.seethrough.mobile.ui.AppRoot
import app.seethrough.mobile.ui.AppViewModel
import app.seethrough.mobile.ui.Screen
import app.seethrough.mobile.ui.SeeThroughTheme

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            SeeThroughTheme { AppRoot(model) }
        }
        if (savedInstanceState == null) handle(intent)
    }

    override fun onStart() {
        super.onStart()
        (application as SeeThroughApp).inFront = true
        SeparationService.dismissResult(this)
    }

    override fun onStop() {
        (application as SeeThroughApp).inFront = false
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.action == Intent.ACTION_SEND) {
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let(model::choosePicture)
        } else if (model.job.value != JobState.Idle) {
            model.open(Screen.Progress) // tapped the notification, or came back while a job runs
        }
    }
}
