package app.seethrough.mobile.ui

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebView
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.MainActivity
import app.seethrough.mobile.SeeThroughApp
import app.seethrough.mobile.data.Settings
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.job.JobState
import app.seethrough.mobile.job.SeparationService
import app.seethrough.mobile.net.FakeServer
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What happens around a job: leaving, coming back, and being told how it ended. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "ko-w360dp-h760dp-port-xhdpi")
class FlowTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SeeThroughApp>()
    private val server = FakeServer()
    /** The server holds the job back until this opens. */
    private val finish = CountDownLatch(1)

    @Before
    fun prepare() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.settings.update { it.copy(server = ServerKind.OWN, ownServer = server.url().toString()) }
        server.onRequest = { path -> if (path.endsWith("/queue/data")) finish.await() }
    }

    @After
    fun stop() {
        finish.countDown()
        server.close()
    }

    private fun waitFor(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun isShown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForJob() = compose.waitUntil(10_000) { app.runner.state.value !is JobState.Running }

    /** Shares a picture into the app and starts the job. */
    private fun startJob(): ActivityScenario<MainActivity> {
        val picture = File(app.cacheDir, "p.png")
        picture.outputStream().use {
            Bitmap.createBitmap(30, 40, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val scenario = ActivityScenario.launch<MainActivity>(
            Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/png")
                .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(picture)),
        )
        waitFor("나누기 시작")
        compose.onNodeWithText("나누기 시작").performClick()
        waitFor("차례를 기다리는 중")
        return scenario
    }

    private fun failingJob() =
        server.job("""{"msg": "process_completed", "success": false, "output": {"error": "CUDA out of memory"}}""")

    @Test
    fun theResultOpensByItself() {
        server.successfulJob()
        startJob().use {
            finish.countDown()
            waitFor("레이어 4개 중 4개 표시")
            assertEquals(JobState.Idle, app.runner.state.value)
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("그림 고르기")
        }
    }

    @Test
    fun otherScreensOfferTheResult() {
        server.successfulJob()
        startJob().use {
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("그림 고르기")
            assertTrue("home shows the running job", isShown("차례를 기다리는 중"))
            finish.countDown()
            waitFor("결과 보기")
            compose.onNodeWithText("결과 보기").performClick()
            waitFor("레이어 4개 중 4개 표시")
        }
    }

    @Test
    fun otherScreensOfferTheReason() {
        failingJob()
        startJob().use {
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("그림 고르기")
            finish.countDown()
            waitFor("이유 보기")
            compose.onNodeWithText("이유 보기").performClick()
            waitFor("CUDA out of memory")
            assertFalse(isShown("이유 보기"))
        }
    }

    @Test
    fun aNotificationLeadsToTheResult() {
        server.successfulJob()
        startJob().use { scenario ->
            assertEquals(SeparationService::class.java.name, shadowOf(app).nextStartedService.component?.className)
            val service = Robolectric.buildService(SeparationService::class.java).create().startCommand(0, 1)
            assertEquals(listOf("차례를 기다리는 중"), notifications())
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("그림 고르기")

            scenario.moveToState(Lifecycle.State.CREATED) // off to another app
            finish.countDown()
            waitForJob()
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue(notifications().toString(), "레이어를 다 나눴어요" in notifications())
            assertTrue("nothing left to keep alive", shadowOf(service.get()).isStoppedBySelf)

            scenario.onActivity { // the user taps it
                InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(it, Intent(app, MainActivity::class.java))
            }
            scenario.moveToState(Lifecycle.State.RESUMED)
            waitFor("레이어 4개 중 4개 표시")
            assertFalse("already there", isShown("결과 보기"))
            assertFalse("레이어를 다 나눴어요" in notifications())
        }
    }

    @Test
    fun noNotificationForWhatIsOnScreen() {
        failingJob()
        startJob().use {
            Robolectric.buildService(SeparationService::class.java).create().startCommand(0, 1)
            finish.countDown()
            waitFor("CUDA out of memory")
            shadowOf(Looper.getMainLooper()).idle()
            assertFalse("레이어를 나누지 못했어요" in notifications())
        }
    }

    private fun notifications() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
        .map { it.extras.getString(Notification.EXTRA_TITLE) }

    @Test
    fun aDownloadFromTheDemoPageOpens() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var page: WebView
            scenario.onActivity { ViewModelProvider(it)[AppViewModel::class.java].open(Screen.WebDemo) }
            waitFor("웹 데모")
            scenario.onActivity { page = it.findViewById<ViewGroup>(android.R.id.content).descendants.filterIsInstance<WebView>().first() }
            assertEquals(Settings.DEMO_PAGE, shadowOf(page).lastLoadedUrl)

            fun offer(path: String) =
                shadowOf(page).downloadListener.onDownloadStart(server.url(path).toString(), "agent", null, null, 0)
            offer("/gone.psd")
            waitFor("결과를 받지 못했어요")
            offer("/gradio_api/file=/out/picture.psd")
            waitFor("레이어 4개 중 4개 표시")
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("로그인하고 그림을 올린 뒤") // the page is still there
        }
    }

    @Test
    fun reopensTheWorkAfterAndroidDroppedTheApp() {
        val psd = File(app.cacheDir, "fixture.psd").apply { writeBytes(Fixtures.bytes("pipeline.psd")) }
        val work = runBlocking { app.works.add("소녀", psd, null) }
        val model = AppViewModel(app, SavedStateHandle(mapOf("viewed_work" to work.id)))
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (model.viewer.value?.state?.value?.layers.isNullOrEmpty()) Thread.sleep(20)
        }
        assertEquals(Screen.Viewer, model.screens.value.last())
        assertEquals(4, model.viewer.value?.state?.value?.layers?.size)
    }
}
