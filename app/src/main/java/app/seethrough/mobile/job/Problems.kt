package app.seethrough.mobile.job

import app.seethrough.mobile.job.Problem.Kind
import app.seethrough.mobile.net.ServerException
import app.seethrough.mobile.psd.PsdException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlinx.coroutines.TimeoutCancellationException

/** Raised when a job ends normally but without a PSD in its output. */
class NoPsdInResultException : IOException("the server returned no PSD")

fun problemOf(error: Throwable): Problem = when (error) {
    is NoAddressException -> Problem(Kind.NO_ADDRESS)
    is ServerException.Http -> when (error.code) {
        401, 403 -> Problem(Kind.ACCESS_DENIED, error.detail)
        429 -> Problem(Kind.BUSY, error.detail)
        in 500..599 -> Problem(Kind.SERVER_DOWN, error.detail)
        else -> Problem(Kind.NOT_SEE_THROUGH, "HTTP ${error.code}")
    }
    is ServerException.NotGradio -> Problem(Kind.NOT_SEE_THROUGH)
    is ServerException.TaskFailed ->
        // ZeroGPU phrases it as "You have exceeded your ... GPU quota (180s requested vs. 60s left)".
        if (error.detail.orEmpty().contains("quota", ignoreCase = true)) {
            Problem(Kind.QUOTA, error.detail)
        } else {
            Problem(Kind.TASK_FAILED, error.detail)
        }
    is PsdException, is NoPsdInResultException, is OutOfMemoryError -> Problem(Kind.BAD_RESULT)
    is TimeoutCancellationException -> Problem(Kind.TIMED_OUT)
    is UnknownHostException -> Problem(Kind.OFFLINE)
    is ConnectException, is NoRouteToHostException, is SocketTimeoutException, is SSLException ->
        Problem(Kind.UNREACHABLE, error.message)
    is IOException ->
        if (error.message.orEmpty().contains("ENOSPC")) Problem(Kind.OUT_OF_SPACE) else Problem(Kind.CONNECTION_LOST, error.message)
    else -> Problem(Kind.TASK_FAILED, error.message ?: error.javaClass.simpleName)
}
