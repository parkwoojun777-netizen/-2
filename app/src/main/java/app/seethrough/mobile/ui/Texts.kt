package app.seethrough.mobile.ui

import androidx.annotation.StringRes
import app.seethrough.mobile.R
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.job.Problem
import app.seethrough.mobile.job.Problem.Kind
import app.seethrough.mobile.job.Stage
import app.seethrough.mobile.psd.PsdException.Reason

@get:StringRes
val Stage.headline: Int
    get() = when (this) {
        Stage.CONNECTING -> R.string.stage_connecting
        Stage.WAKING -> R.string.stage_waking
        Stage.UPLOADING -> R.string.stage_uploading
        Stage.QUEUED -> R.string.stage_queued
        Stage.SEPARATING -> R.string.stage_separating
        Stage.DOWNLOADING -> R.string.stage_downloading
        Stage.OPENING -> R.string.stage_opening
    }

@get:StringRes
val Problem.title: Int
    get() = when (kind) {
        Kind.NO_ADDRESS -> R.string.problem_no_address
        Kind.OFFLINE -> R.string.problem_offline
        Kind.UNREACHABLE -> R.string.problem_unreachable
        Kind.SERVER_DOWN -> R.string.problem_server_down
        Kind.ACCESS_DENIED -> R.string.problem_access
        Kind.BUSY -> R.string.problem_busy
        Kind.NOT_SEE_THROUGH -> R.string.problem_not_see_through
        Kind.QUOTA -> R.string.problem_quota
        Kind.TASK_FAILED -> R.string.problem_task
        Kind.CONNECTION_LOST -> R.string.problem_lost
        Kind.TIMED_OUT -> R.string.problem_timeout
        Kind.BAD_RESULT -> R.string.problem_result
        Kind.OUT_OF_SPACE -> R.string.problem_space
    }

@StringRes
fun Problem.advice(server: ServerKind): Int = when (kind) {
    Kind.NO_ADDRESS -> R.string.problem_no_address_text
    Kind.OFFLINE -> R.string.problem_offline_text
    // Only an address the user typed can be wrong.
    Kind.UNREACHABLE ->
        if (server == ServerKind.OWN) R.string.problem_unreachable_text else R.string.problem_server_down_text
    Kind.SERVER_DOWN -> R.string.problem_server_down_text
    Kind.ACCESS_DENIED -> R.string.problem_access_text
    Kind.BUSY -> R.string.problem_busy_text
    Kind.NOT_SEE_THROUGH -> R.string.problem_not_see_through_text
    Kind.QUOTA -> R.string.problem_quota_text
    Kind.TASK_FAILED -> R.string.problem_task_text
    Kind.CONNECTION_LOST -> R.string.problem_lost_text
    Kind.TIMED_OUT -> R.string.problem_timeout_text
    Kind.BAD_RESULT -> R.string.problem_result_text
    Kind.OUT_OF_SPACE -> R.string.problem_space_text
}

@get:StringRes
val Reason.message: Int
    get() = when (this) {
        Reason.NOT_A_PSD -> R.string.error_psd_not
        Reason.UNSUPPORTED -> R.string.error_psd_unsupported
        Reason.TOO_LARGE -> R.string.error_psd_memory
        Reason.NO_LAYERS -> R.string.error_psd_no_layers
        Reason.CORRUPT -> R.string.error_psd_corrupt
    }

/** Korean names for settings See-through servers are known to offer; others keep their own label. */
fun optionLabel(label: String): String {
    val l = label.lowercase()
    return when {
        "random" in l && "seed" in l -> "시드 무작위"
        "seed" in l -> "시드"
        "resolution" in l && "depth" in l -> "깊이 해상도"
        "resolution" in l -> "해상도"
        "split" in l || "tblr" in l -> "팔·눈·귀를 좌우로 나누기"
        "step" in l && "depth" in l -> "깊이 추론 단계"
        "step" in l -> "추론 단계"
        else -> label
    }
}
