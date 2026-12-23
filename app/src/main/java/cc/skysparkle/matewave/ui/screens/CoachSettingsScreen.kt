package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.coach.CoachClient
import cc.skysparkle.matewave.coach.CoachMessage
import cc.skysparkle.matewave.coach.CoachSettings
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.ui.theme.whiteOutlinedTextFieldColors
import kotlinx.coroutines.launch

/**
 * Coach settings: the optional AI (endpoint, model and API key). The key is saved encrypted with
 * the Android KeyStore and is never shown again after saving.
 */
@Composable
fun CoachSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var enabled by remember { mutableStateOf(CoachSettings.cloudEnabled(context)) }
    var baseUrl by remember { mutableStateOf(CoachSettings.baseUrl(context)) }
    var model by remember { mutableStateOf(CoachSettings.model(context)) }
    var hasKey by remember { mutableStateOf(CoachSettings.hasApiKey(context)) }
    var keyDraft by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeOk by remember { mutableStateOf(true) }
    var testing by remember { mutableStateOf(false) }
    var testMessage by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf(false) }

    GlassScaffold(
        title = stringResource(R.string.coach_settings_title),
        onBack = onBack
    ) {
        Text(
            stringResource(R.string.coach_settings_intro),
            color = ink.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall
        )

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.coach_settings_ai),
                        color = ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(R.string.coach_settings_ai_subtitle),
                        color = ink.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = { enabled = it },
                    colors = SwitchDefaults.colors(
                        checkedTrackColor = ChessGreen,
                        checkedThumbColor = OnAccent,
                        uncheckedTrackColor = ink.copy(alpha = 0.15f),
                        uncheckedThumbColor = Color.White.copy(alpha = 0.7f)
                    )
                )
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.coach_settings_base_url),
                color = ink.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(CoachSettings.DEFAULT_BASE_URL, color = ink.copy(alpha = 0.35f)) },
                colors = whiteOutlinedTextFieldColors()
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.coach_settings_model),
                color = ink.copy(alpha = 0.7f),
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(CoachSettings.DEFAULT_MODEL, color = ink.copy(alpha = 0.35f)) },
                colors = whiteOutlinedTextFieldColors()
            )
            Spacer(Modifier.height(10.dp))
            GlassOutlinedButton(
                onClick = {
                    baseUrl = CoachSettings.DEFAULT_BASE_URL
                    model = CoachSettings.DEFAULT_MODEL
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.coach_settings_restore_defaults), color = ink)
            }
        }

        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.coach_settings_key),
                    color = ink,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    stringResource(if (hasKey) R.string.coach_settings_key_saved else R.string.coach_settings_key_none),
                    color = if (hasKey) ChessGreen else ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyDraft,
                onValueChange = { keyDraft = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                placeholder = {
                    Text(stringResource(R.string.coach_settings_key_hint), color = ink.copy(alpha = 0.35f))
                },
                colors = whiteOutlinedTextFieldColors()
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassOutlinedButton(
                    onClick = {
                        val key = keyDraft.trim()
                        if (key.isEmpty()) {
                            notice = null
                            testMessage = null
                        } else {
                            CoachSettings.saveApiKey(context, key)
                            keyDraft = ""
                            hasKey = true
                            noticeOk = true
                            notice = null
                        }
                    },
                    enabled = keyDraft.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.coach_settings_key_save), color = ink, style = MaterialTheme.typography.labelLarge)
                }
                GlassOutlinedButton(
                    onClick = {
                        CoachSettings.clearApiKey(context)
                        keyDraft = ""
                        hasKey = false
                        testMessage = null
                    },
                    enabled = hasKey,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.coach_settings_key_clear), color = ink, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        notice?.let { message ->
            Text(
                message,
                color = if (noticeOk) ChessGreen else Color(0xFFFF6B6B),
                style = MaterialTheme.typography.bodySmall
            )
        }
        testMessage?.let { message ->
            Text(
                message,
                color = if (testOk) ChessGreen else Color(0xFFFF6B6B),
                style = MaterialTheme.typography.bodySmall
            )
        }

        GlassButton(
            onClick = {
                CoachSettings.setCloudEnabled(context, enabled)
                CoachSettings.setBaseUrl(context, baseUrl)
                CoachSettings.setModel(context, model)
                val key = keyDraft.trim()
                if (key.isNotEmpty()) {
                    CoachSettings.saveApiKey(context, key)
                    keyDraft = ""
                    hasKey = true
                }
                noticeOk = true
                notice = context.getString(R.string.coach_settings_saved)
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.coach_settings_save), color = OnAccent, fontWeight = FontWeight.Bold)
        }

        GlassOutlinedButton(
            onClick = {
                val url = baseUrl.trim()
                val name = model.trim()
                val key = keyDraft.trim().ifEmpty { CoachSettings.apiKey(context).orEmpty() }
                when {
                    !url.startsWith("https://") -> {
                        testOk = false
                        testMessage = context.getString(R.string.coach_settings_https)
                    }
                    key.isBlank() -> {
                        testOk = false
                        testMessage = context.getString(R.string.coach_settings_key_required)
                    }
                    name.isBlank() -> {
                        testOk = false
                        testMessage = context.getString(R.string.coach_settings_key_required)
                    }
                    else -> {
                        testing = true
                        testMessage = null
                        scope.launch {
                            val result = CoachClient.complete(
                                baseUrl = url,
                                model = name,
                                apiKey = key,
                                messages = listOf(CoachMessage("user", "Reply with the single word: OK")),
                                temperature = 0.0,
                                res = context.resources
                            )
                            testing = false
                            result.onSuccess {
                                testOk = true
                                testMessage = context.getString(R.string.coach_settings_test_ok)
                            }.onFailure { e ->
                                testOk = false
                                testMessage = context.getString(
                                    R.string.coach_settings_test_fail,
                                    e.message ?: "network error"
                                )
                            }
                        }
                    }
                }
            },
            enabled = !testing,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (testing) {
                CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.width(18.dp).height(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.coach_settings_testing), color = ink)
            } else {
                Text(stringResource(R.string.coach_settings_test), color = ink)
            }
        }
    }
}
