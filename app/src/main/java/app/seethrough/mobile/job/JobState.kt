package app.seethrough.mobile.job

import app.seethrough.mobile.data.Work
import java.io.File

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
    ) : JobState

    data class Done(val work: Work) : JobState

    data class Failed(val title: String, val problem: Problem) : JobState
}

/** Why something involving the server did not work, in terms the user can act on. */
data class Problem(val kind: Kind, val detail: String? = null) {
    enum class Kind {
        NO_ADDRESS,
        OFFLINE,
        UNREACHABLE,
        SERVER_DOWN,
        ACCESS_DENIED,
        BUSY,
        NOT_SEE_THROUGH,
        QUOTA,
        TASK_FAILED,
        CONNECTION_LOST,
        TIMED_OUT,
        BAD_RESULT,
        OUT_OF_SPACE,
    }
}
