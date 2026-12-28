package app.seethrough.mobile.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where the AI model runs. */
enum class ServerKind { DEMO, OWN }

data class Settings(
    val server: ServerKind = ServerKind.DEMO,
    val ownServer: String = "",
    val hfToken: String = "",
) {
    /** Null when the user picked their own server but has not entered a usable address. */
    val serverUrl: HttpUrl?
        get() = when (server) {
            ServerKind.DEMO -> DEMO_URL
            ServerKind.OWN -> parseAddress(ownServer)
        }

    companion object {
        val DEMO_URL = "https://24yearsold-see-through-demo.hf.space/".toHttpUrl()
        const val DEMO_PAGE = "https://huggingface.co/spaces/24yearsold/see-through-demo"

        /** Goes on to the demo once signed in. */
        const val DEMO_LOGIN = "https://huggingface.co/login?next=%2Fspaces%2F24yearsold%2Fsee-through-demo"

        /** Accepts what people type: "192.168.0.5:7860" as well as a full URL. */
        fun parseAddress(typed: String): HttpUrl? {
            val trimmed = typed.trim().ifEmpty { return null }
            val url = if ("://" in trimmed) {
                trimmed.toHttpUrlOrNull()
            } else {
                // A bare port or LAN address is a server at home; anything else is a public https link.
                "https://$trimmed".toHttpUrlOrNull()?.let { guess ->
                    val isLocal = guess.port != 443 || guess.host.all { it.isDigit() || it == '.' } ||
                        guess.host == "localhost" || guess.host.endsWith(".local")
                    if (isLocal) "http://$trimmed".toHttpUrlOrNull() else guess
                }
            }
            return url?.newBuilder()?.query(null)?.fragment(null)?.build()
        }
    }
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(
        Settings(
            server = prefs.getString(KEY_SERVER, null)
                ?.let { saved -> ServerKind.entries.find { it.name == saved } } ?: ServerKind.DEMO,
            ownServer = prefs.getString(KEY_OWN_SERVER, null).orEmpty(),
            hfToken = prefs.getString(KEY_HF_TOKEN, null).orEmpty(),
        ),
    )
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    fun update(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        _settings.value = next
        prefs.edit {
            putString(KEY_SERVER, next.server.name)
            putString(KEY_OWN_SERVER, next.ownServer)
            putString(KEY_HF_TOKEN, next.hfToken)
        }
    }

    private companion object {
        const val KEY_SERVER = "server"
        const val KEY_OWN_SERVER = "own_server"
        const val KEY_HF_TOKEN = "hf_token"
    }
}
