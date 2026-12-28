package app.seethrough.mobile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.BuildConfig
import app.seethrough.mobile.R
import app.seethrough.mobile.data.ServerKind

@Composable
fun SettingsScreen(model: AppViewModel) {
    val settings by model.settings.collectAsStateWithLifecycle()
    val check by model.serverCheck.collectAsStateWithLifecycle()
    // Until the button is pressed there is nothing to report, whatever an earlier check found.
    var asked by rememberSaveable(settings) { mutableStateOf(false) }
    val links = LocalUriHandler.current

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(stringResource(R.string.settings), model::back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading(R.string.prepare_server)
            Column(Modifier.selectableGroup()) {
                ServerChoice(R.string.server_demo, settings.server == ServerKind.DEMO) {
                    model.changeSettings { it.copy(server = ServerKind.DEMO) }
                }
                ServerChoice(R.string.server_own, settings.server == ServerKind.OWN) {
                    model.changeSettings { it.copy(server = ServerKind.OWN) }
                }
            }
            when (settings.server) {
                ServerKind.DEMO -> {
                    // Fields keep their own text: feeding back the saved value drops fast keystrokes.
                    var token by rememberSaveable { mutableStateOf(settings.hfToken) }
                    Text(
                        stringResource(R.string.settings_token_steps),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    SecondaryButton(R.string.settings_token_make, { links.openUri(NEW_TOKEN_PAGE) }, Modifier.fillMaxWidth())
                    OutlinedTextField(
                        token,
                        {
                            token = it
                            model.changeSettings { saved -> saved.copy(hfToken = it.trim()) }
                        },
                        Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.settings_token_label)) },
                        placeholder = { Text("hf_…") },
                        supportingText = { Text(stringResource(R.string.settings_token_help)) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                    )
                }
                ServerKind.OWN -> {
                    var address by rememberSaveable { mutableStateOf(settings.ownServer) }
                    OutlinedTextField(
                        address,
                        {
                            address = it
                            model.changeSettings { saved -> saved.copy(ownServer = it.trim()) }
                        },
                        Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.settings_own_label)) },
                        placeholder = { Text(stringResource(R.string.settings_own_hint)) },
                        supportingText = { Text(stringResource(R.string.settings_own_help)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        singleLine = true,
                    )
                }
            }

            val checking = asked && check is ServerCheck.Checking
            SecondaryButton(
                if (checking) R.string.settings_checking else R.string.settings_check,
                {
                    asked = true
                    model.checkServer()
                },
                Modifier.fillMaxWidth(),
                enabled = !checking && settings.serverUrl != null,
            )
            if (asked) {
                when (val result = check) {
                    ServerCheck.Checking -> Unit
                    is ServerCheck.Ready -> Text(stringResource(R.string.settings_ok), style = MaterialTheme.typography.titleMedium)
                    is ServerCheck.Failed -> ProblemCard(result.problem, settings.server) {}
                }
            }

            Heading(R.string.settings_about)
            Text(
                stringResource(R.string.settings_about_text),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    BuildConfig.VERSION_NAME,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton({ links.openUri(PROJECT_PAGE) }) { Text(stringResource(R.string.settings_project)) }
            }
        }
    }
}

@Composable
private fun Heading(text: Int) = Text(
    stringResource(text),
    Modifier.padding(top = 12.dp).semantics { heading() },
    style = MaterialTheme.typography.titleLarge,
)

@Composable
private fun ServerChoice(label: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge)
    }
}

/** Opens with the form filled in: a token that can only read, named after this app. */
private const val NEW_TOKEN_PAGE = "https://huggingface.co/settings/tokens/new?tokenType=read&displayName=See-through"
private const val PROJECT_PAGE = "https://github.com/shitagaki-lab/see-through"
