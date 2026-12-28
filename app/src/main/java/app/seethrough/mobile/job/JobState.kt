package app.seethrough.mobile.job

import app.seethrough.mobile.data.Work
import java.io.File
import kotlin.time.Duration

enum class Stage { CONNECTING, WAKING, UPLOADING, QUEUED, SEPARATING, DOWNLOADING, OPENING }

sealed interface JobState {
    data object Idle : JobState

    data class Running(
        val title: String,
        val picture: File,
        val startedAt: Long,
        val stage: Stage = Stage.CONNECTING,
        /** Progress within the stage, or null when the server does not say. */
        val fraction: Float? = null,
        /** Jobs in front of this one while [Stage.QUEUED]. */
        val ahead: Int = 0,
        /** How long the server's recent jobs took, or null when it does not say. */
        val usualSeconds: Int? = null,
    ) : JobState

    data class Done(val work: Work) : JobState

    data class Failed(val title: String, val problem: Problem) : JobState
}

/**
 * Why something involving the server did not work, in terms the user can act on. [detail] is the
 * server's own explanation, and [retryIn] the time it wants to be left alone.
 */
data class Problem(val kind: Kind, val detail: String? = null, val retryIn: Duration? = null) {
    enum class Kind {
        NO_ADDRESS,
        OFFLINE,
        UNREACHABLE,
        SERVER_DOWN,
        ACCESS_DENIED,
        BAD_TOKEN,
        BUSY,
        NOT_SEE_THROUGH,
        /** No free GPU time left for people without an account. */
        GUEST_QUOTA,
        /** The user's own account has no GPU time left. */
        QUOTA,
        /** The demo stops jobs that take longer than it allows. */
        CUT_OFF,
        TASK_FAILED,
        CONNECTION_LOST,
        TIMED_OUT,
        BAD_RESULT,
        OUT_OF_SPACE,
    }
}
