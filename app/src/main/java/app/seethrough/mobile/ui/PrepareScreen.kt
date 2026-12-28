package app.seethrough.mobile.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.seethrough.mobile.R
import app.seethrough.mobile.data.ServerKind
import app.seethrough.mobile.job.Problem
import app.seethrough.mobile.net.SeparationApi
import app.seethrough.mobile.net.ServerOption
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

@Composable
fun PrepareScreen(model: AppViewModel) {
    val picture by model.picture.collectAsStateWithLifecycle()
    val settings by model.settings.collectAsStateWithLifecycle()
    val check by model.serverCheck.collectAsStateWithLifecycle()
    val chosen by model.chosen.collectAsStateWithLifecycle()
    val current = picture ?: return

    // The result comes minutes later, so this is the moment a notification makes sense. The job
    // runs the same whichever way the user answers.
    val askNotifications = rememberLauncherForActivityResult(RequestPermission()) { model.start() }

    // Also re-checks after a visit to the settings screen.
    LifecycleStartEffect(settings) {
        if (model.serverCheck.value !is ServerCheck.Ready) model.checkServer()
        onStopOrDispose { }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(stringResource(R.string.prepare_title), model::back)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                remember(current) { current.preview.asImageBitmap() },
                null,
                // Leaves room for what went wrong and the button that fixes it.
                Modifier.heightIn(max = if (check is ServerCheck.Failed) 160.dp else 300.dp)
                    .clip(MaterialTheme.shapes.large).checkerboard(),
            )

            Section(R.string.prepare_server) {
                val servers = listOf(ServerKind.DEMO to R.string.server_demo, ServerKind.OWN to R.string.server_own)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    servers.forEachIndexed { i, (kind, label) ->
                        SegmentedButton(
                            selected = settings.server == kind,
                            onClick = { model.changeSettings { it.copy(server = kind) } },
                            shape = SegmentedButtonDefaults.itemShape(i, servers.size, MaterialTheme.shapes.medium),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) { Text(stringResource(label), style = MaterialTheme.typography.titleSmall) }
                    }
                }
                when {
                    settings.server == ServerKind.DEMO && settings.hfToken.isEmpty() -> NoteWithAction(
                        stringResource(R.string.server_demo_guest_note), R.string.enter_token,
                    ) { model.open(Screen.Settings) }
                    settings.server == ServerKind.DEMO -> Note(stringResource(R.string.server_demo_note))
                    settings.serverUrl == null -> NoteWithAction(
                        stringResource(R.string.server_own_missing), R.string.server_enter,
                    ) { model.open(Screen.Settings) }
                    else -> NoteWithAction(
                        stringResource(R.string.server_own_note, settings.ownServer), R.string.server_change,
                    ) { model.open(Screen.Settings) }
                }
                (check as? ServerCheck.Failed)?.takeIf { it.problem.kind != Problem.Kind.NO_ADDRESS }?.let {
                    ProblemCard(it.problem, settings.server) {
                        if (it.problem.kind == Problem.Kind.BAD_TOKEN) {
                            TextButton({ model.open(Screen.Settings) }) { Text(stringResource(R.string.enter_token)) }
                        } else {
                            TextButton(model::checkServer) { Text(stringResource(R.string.retry)) }
                        }
                        if (settings.server == ServerKind.DEMO && it.problem.kind != Problem.Kind.OFFLINE) {
                            TextButton({ model.open(Screen.WebDemo) }) { Text(stringResource(R.string.open_web_demo)) }
                        }
                    }
                }
            }

            if (check !is ServerCheck.Failed) Options(check, settings.server, chosen, model::choose)
        }

        PrimaryButton(
            R.string.start,
            onClick = {
                if (Build.VERSION.SDK_INT >= 33) {
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    model.start()
                }
            },
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            enabled = check !is ServerCheck.Failed && settings.serverUrl != null,
        )
    }
}

@Composable
private fun Section(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun NoteWithAction(text: String, action: Int, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Note(text, Modifier.weight(1f))
        TextButton(onClick) { Text(stringResource(action)) }
    }
}

/** What went wrong and what to do about it. */
@Composable
fun ProblemCard(problem: Problem, server: ServerKind, actions: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, top = 16.dp, end = 8.dp, bottom = 6.dp)) {
            Text(stringResource(problem.title), style = MaterialTheme.typography.titleMedium)
            Note(problem.advice(server), Modifier.padding(top = 4.dp, end = 8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
        }
    }
}

@Composable
private fun Options(
    check: ServerCheck,
    server: ServerKind,
    chosen: Map<String, JsonElement>,
    onChoose: (String, JsonElement) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.options), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.rotate(if (open) 180f else 0f))
            }
            AnimatedVisibility(open) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val options = (check as? ServerCheck.Ready)?.api?.options
                    when {
                        options == null -> Note(stringResource(R.string.options_loading))
                        options.isEmpty() -> Note(stringResource(R.string.options_none))
                        else -> options.forEach {
                            OptionControl(it, chosen[it.label]) { value -> onChoose(it.label, value) }
                            if (server == ServerKind.DEMO && isResolution(it.label)) {
                                Note(stringResource(R.string.options_resolution_note))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionControl(option: ServerOption, chosen: JsonElement?, onChoose: (JsonElement) -> Unit) {
    val label = optionLabel(option.label)
    val picked = chosen as? JsonPrimitive
    when (option) {
        is ServerOption.Toggle -> {
            val on = picked?.booleanOrNull ?: option.default
            Row(
                Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { onChoose(JsonPrimitive(it)) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(on, onCheckedChange = null)
            }
        }
        is ServerOption.Slider -> {
            val value = picked?.doubleOrNull ?: option.default
            val steps = ((option.max - option.min) / option.step).roundToInt()
            Column {
                Row {
                    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(SeparationApi.numberValue(value).content, style = MaterialTheme.typography.titleMedium)
                }
                Slider(
                    value = value.toFloat(),
                    onValueChange = { raw ->
                        // Snap here instead of using `steps`, which draws a tick for every one.
                        val n = ((raw - option.min) / option.step).roundToInt().coerceIn(0, steps)
                        onChoose(SeparationApi.numberValue((option.min + n * option.step).coerceAtMost(option.max)))
                    },
                    valueRange = option.min.toFloat()..option.max.toFloat(),
                )
            }
        }
        is ServerOption.Number -> {
            var typed by rememberSaveable(option.label) {
                mutableStateOf((picked?.doubleOrNull ?: option.default)?.let { SeparationApi.numberValue(it).content }.orEmpty())
            }
            OutlinedTextField(
                typed,
                onValueChange = { text ->
                    typed = text.filter { it.isDigit() || it == '-' || it == '.' }.take(12)
                    typed.toDoubleOrNull()?.let { onChoose(SeparationApi.numberValue(it)) }
                },
                Modifier.fillMaxWidth(),
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        }
        is ServerOption.Choice -> {
            var open by remember { mutableStateOf(false) }
            val value = chosen ?: option.default
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Box {
                    TextButton({ open = true }, Modifier.widthIn(max = 200.dp)) {
                        Text(
                            option.choices.find { it.second == value }?.first
                                ?: (value as? JsonPrimitive)?.contentOrNull.orEmpty(),
                        )
                    }
                    DropdownMenu(open, { open = false }) {
                        option.choices.forEach { (shown, choice) ->
                            DropdownMenuItem({ Text(shown) }, {
                                onChoose(choice)
                                open = false
                            })
                        }
                    }
                }
            }
        }
    }
}
