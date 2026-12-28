package app.seethrough.mobile.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.inspector.WindowInspector
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.withTranslation
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.MainActivity
import app.seethrough.mobile.SeeThroughApp
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.net.FakeServer
import java.io.File
import java.util.concurrent.TimeUnit.MILLISECONDS
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.ParameterizedRobolectricTestRunner.Parameters
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * Walks through every screen in several looks. Pictures of what it saw end up in
 * `app/build/screens`, for a person to check.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensTest(private val look: String, qualifiers: String, fontScale: Float) {
    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun looks() = listOf(
            arrayOf<Any>("light", "ko-w360dp-h760dp-port-notnight-xhdpi", 1f),
            arrayOf<Any>("dark", "ko-w360dp-h760dp-port-night-xhdpi", 1f),
            arrayOf<Any>("landscape", "ko-w760dp-h360dp-land-notnight-xhdpi", 1f),
            arrayOf<Any>("large-text", "ko-w320dp-h640dp-port-notnight-xhdpi", 1.6f),
        )
    }

    init {
        RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
    }

    @get:Rule
    val compose = createEmptyComposeRule()

    private val app = ApplicationProvider.getApplicationContext<SeeThroughApp>()
    private val server = FakeServer()

    @Before
    fun allowNotifications() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    @After
    fun stop() = server.close()

    private fun useServer() = app.settings.update { it.copy(server = ServerKind.OWN, ownServer = server.url().toString()) }

    /** The official demo as the app sees it, played by the fake server. Hugging Face knows no tokens yet. */
    private fun useDemo() {
        server.replies["/config"] = MockResponse(body = Fixtures.bytes("config-demo.json").decodeToString())
        server.replies["/api/whoami-v2"] = MockResponse(code = 401)
        app.http = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.newBuilder().scheme("http").host(server.url().host).port(server.url().port).build()
            chain.proceed(chain.request().newBuilder().url(url).build())
        }.build()
    }

    private fun addWork() = runBlocking {
        val psd = File(app.cacheDir, "fixture.psd").apply { writeBytes(Fixtures.bytes("pipeline.psd")) }
        app.works.add("바람 부는 날", psd, psd)
    }

    private fun sharePicture(): Intent {
        val picture = File(app.cacheDir, "바람 부는 날.png")
        val bitmap = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF88AACC.toInt()) }
        picture.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Intent(app, MainActivity::class.java).setAction(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, Uri.fromFile(picture))
    }

    private fun open(intent: Intent = Intent(app, MainActivity::class.java)) = ActivityScenario.launch<MainActivity>(intent)

    private fun waitFor(text: String): SemanticsNodeInteraction {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        return compose.onAllNodesWithText(text, substring = true).onFirst()
    }

    /** Everything on the screen: the activity's window, then any dialog or sheet on top of it. */
    private fun shoot(name: String) {
        compose.waitForIdle()
        val windows = WindowInspector.getGlobalWindowViews()
        val screen = Bitmap.createBitmap(windows.maxOf { it.width }, windows.maxOf { it.height }, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(screen)
        for (window in windows) {
            val corner = IntArray(2).also(window::getLocationOnScreen)
            canvas.withTranslation(corner[0].toFloat(), corner[1].toFloat()) { window.draw(this) }
        }
        val file = File("build/screens/$name-$look.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { screen.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun home() {
        open().use {
            waitFor("그림 고르기")
            shoot("home-empty")
        }
        addWork()
        open().use {
            waitFor("작업")
            shoot("home")
            compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("삭제"))
            waitFor("레이어 4개")
            compose.onNodeWithContentDescription("삭제").performClick()
            waitFor("이 작업을 삭제할까요?")
            shoot("delete")
        }
    }

    @Test
    fun viewer() {
        addWork()
        open().use {
            waitFor("바람 부는 날").performClick()
            waitFor("레이어 4개 중 4개 표시")
            shoot("viewer")
            compose.onNodeWithText("앞머리").performClick()
            waitFor("좌우로 나누기")
            compose.onNodeWithContentDescription("앞머리 숨기기").performClick()
            waitFor("레이어 4개 중 3개 표시")
            shoot("viewer-selected")
            compose.onNodeWithText("내보내기").performClick()
            shoot("export")
            waitFor("PSD 공유").performScrollTo()
        }
    }

    @Test
    fun separating() {
        useServer()
        server.replies["/gradio_api/queue/data"] = MockResponse.Builder()
            .body(
                "data: {\"msg\": \"process_starts\", \"eta\": 86.7}\n\n" +
                    "data: {\"msg\": \"progress\", \"progress_data\": [{\"index\": 13, \"length\": 30}]}\n\n" +
                    "data: {\"msg\": \"heartbeat\"}\n\n".repeat(1000),
            )
            .throttleBody(128, 100, MILLISECONDS)
            .build()
        open(sharePicture()).use {
            waitFor("세부 설정").performScrollTo().performClick()
            waitFor("해상도").performScrollTo()
            shoot("prepare")
            compose.onNodeWithText("나누기 시작").performClick()
            waitFor("레이어를 나누는 중 43%")
            waitFor("보통 2분쯤 걸려요")
            shoot("progress")
            compose.onNodeWithText("취소").performScrollTo().performClick()
            waitFor("그림 고르기")
        }
    }

    @Test
    fun theOfficialDemo() {
        useDemo()
        server.job(
            """{"msg": "process_completed", "success": false, "output": {"title": "ZeroGPU quota exceeded", "error": "You have exceeded your ZeroGPU runs limit. Authenticate with a Hugging Face token for more quota - https://huggingface.co/settings/tokens"}}""",
        )
        open(sharePicture()).use {
            waitFor("토큰 없이는 거절될 때가 많아요")
            waitFor("세부 설정").performScrollTo().performClick()
            waitFor("공식 데모에서는 기본값이 알맞아요").performScrollTo()
            shoot("prepare-demo")
            compose.onNodeWithText("나누기 시작").performClick()
            waitFor("토큰이 필요해요")
            shoot("failed-guest")

            compose.onNodeWithText("토큰 넣기").performScrollTo().performClick()
            compose.onNode(hasText("Hugging Face 토큰")).performScrollTo().performTextInput("hf_mine")
            compose.onNodeWithText("연결 확인").performScrollTo().performClick()
            waitFor("토큰이 맞지 않아요").performScrollTo()
            shoot("settings-bad-token")

            server.replies["/api/whoami-v2"] = MockResponse(body = """{"name": "someone"}""")
            compose.onNodeWithText("연결 확인").performScrollTo().performClick()
            waitFor("연결됐어요")
            // The demo sends its pictures of the layers along, which the app has no use for.
            server.job(
                """{"msg": "process_completed", "success": true, "output": {"data": [{"path": "/out/picture.psd", "orig_name": "seethrough_output.psd"}, [{"image": {"path": "/out/face.webp"}, "caption": "face"}]]}}""",
            )
            compose.onNodeWithContentDescription("뒤로").performClick()
            waitFor("다시 시도").performScrollTo().performClick()
            waitFor("레이어 4개 중 4개 표시")
        }
    }

    @Test
    fun failing() {
        useServer()
        app.settings.update { it.copy(hfToken = "hf_mine") }
        server.job(
            """{"msg": "process_completed", "success": false, "output": {"error": "You have exceeded your free GPU quota (180s requested vs. 60s left). Try again in 21:13:05"}}""",
        )
        open(sharePicture()).use {
            waitFor("나누기 시작").performClick()
            waitFor("오늘 무료 사용량을 다 썼어요")
            waitFor("약 21시간 뒤에 다시 쓸 수 있어요")
            shoot("failed")

            server.job("""{"msg": "process_completed", "success": false, "output": {"title": "ZeroGPU worker error", "error": "GPU task aborted"}}""")
            compose.onNodeWithText("다시 시도").performScrollTo().performClick()
            waitFor("서버가 작업을 중간에 끊었어요")
            shoot("failed-cut-off")
            compose.onNodeWithText("세부 설정 바꾸기").performScrollTo().performClick()
            waitFor("나누기 시작")
        }
        server.replies["/config"] = MockResponse(code = 404)
        open(sharePicture()).use {
            waitFor("See-through 서버가 아니에요")
            shoot("prepare-problem")
        }
    }

    @Test
    fun settings() {
        open().use {
            compose.onNodeWithContentDescription("설정").performClick()
            waitFor("Create token")
            shoot("settings-demo")
            compose.onNodeWithText("내 PC").performClick()
            compose.onNode(hasText("PC 서버 주소")).performTextInput(server.url().toString())
            compose.onNodeWithText("연결 확인").performScrollTo().performClick()
            waitFor("연결됐어요")
            shoot("settings-own")
        }
    }
}
