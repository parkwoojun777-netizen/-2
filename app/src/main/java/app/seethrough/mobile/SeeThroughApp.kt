package app.seethrough.mobile

import android.app.Application
import app.seethrough.mobile.data.SettingsStore
import app.seethrough.mobile.data.WorkStore
import app.seethrough.mobile.job.SeparationRunner
import app.seethrough.mobile.job.SeparationService
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

class SeeThroughApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val settings by lazy { SettingsStore(this) }
    val works by lazy { WorkStore(File(filesDir, "works")) }
    /** Tests put their own server behind it. */
    var http = OkHttpClient()

    /** Whether the user is looking at the app right now. */
    @Volatile
    var inFront = false

    val runner by lazy { SeparationRunner(scope, http, works, File(cacheDir, "job")) }

    override fun onCreate() {
        super.onCreate()
        SeparationService.createChannels(this)
        scope.launch { works.refresh() }
    }
}
