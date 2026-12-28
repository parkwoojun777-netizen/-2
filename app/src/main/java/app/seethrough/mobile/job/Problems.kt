package app.seethrough.mobile.job

import app.seethrough.mobile.data.Settings
import app.seethrough.mobile.job.Problem.Kind
import app.seethrough.mobile.net.ServerException
import app.seethrough.mobile.psd.PsdException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.TimeoutCancellationException

/** Raised when a job ends normally but without a PSD in its output. */
class NoPsdInResultException : IOException("the server returned no PSD")

fun problemOf(error: Throwable, settings: Settings): Problem = when (error) {
    is NoAddressException -> Problem(Kind.NO_ADDRESS)
    is ServerException.Http -> when (error.code) {
        401, 403 -> Problem(Kind.ACCESS_DENIED, error.detail)
        429 -> Problem(Kind.BUSY, error.detail)
        in 500..599 -> Problem(Kind.SERVER_DOWN, error.detail)
        else -> Problem(Kind.NOT_SEE_THROUGH, "HTTP ${error.code}")
    }
    is ServerException.NotGradio -> Problem(Kind.NOT_SEE_THROUGH)
    is ServerException.BadToken -> Problem(Kind.BAD_TOKEN)
    is ServerException.TaskFailed ->
        Problem(kindOf(error, isGuest = settings.hfToken.isBlank()), error.detail, waitIn(error.detail.orEmpty()))
    is PsdException, is NoPsdInResultException, is OutOfMemoryError -> Problem(Kind.BAD_RESULT)
    is TimeoutCancellationException -> Problem(Kind.TIMED_OUT)
    is UnknownHostException -> Problem(Kind.OFFLINE)
    is ConnectException, is NoRouteToHostException, is SocketTimeoutException, is SSLException ->
        Problem(Kind.UNREACHABLE, error.message)
    is IOException ->
        if (error.message.orEmpty().contains("ENOSPC")) Problem(Kind.OUT_OF_SPACE) else Problem(Kind.CONNECTION_LOST, error.message)
    else -> Problem(Kind.TASK_FAILED, error.message ?: error.javaClass.simpleName)
}

/** The official demo runs on ZeroGPU, which refuses jobs for reasons that have nothing to do with the picture. */
private fun kindOf(failure: ServerException.TaskFailed, isGuest: Boolean): Kind {
    val text = "${failure.title} ${failure.detail}".lowercase()
    return when {
        // "Illegal duration": without an account, a single run may cost more than the whole allowance.
        "quota" in text || "illegal duration" in text -> if (isGuest) Kind.GUEST_QUOTA else Kind.QUOTA
        "queue timeout" in text || "no gpu was available" in text -> Kind.BUSY
        "gpu task aborted" in text -> Kind.CUT_OFF
        else -> Kind.TASK_FAILED
    }
}

/** Reads "Try again in 3:20:11" or "Try again in 1 day, 2:03:04", the way Python writes a time span. */
private fun waitIn(text: String): Duration? =
    Regex("""Try again in (?:(\d+) days?, )?(\d+):(\d+):(\d+)""").find(text)?.destructured?.let { (d, h, m, s) ->
        (d.toIntOrNull() ?: 0).days + h.toInt().hours + m.toInt().minutes + s.toInt().seconds
    }
