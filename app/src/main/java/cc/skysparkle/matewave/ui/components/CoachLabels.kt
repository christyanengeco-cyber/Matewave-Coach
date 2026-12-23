package cc.skysparkle.matewave.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachCause
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.CoachTheme
import cc.skysparkle.matewave.coach.GamePhase

/**
 * Localized names of the coach enums for Compose. The enum `label` stays English because it is
 * also used in the prompts sent to the AI.
 */

@Composable
fun CoachTheme.localLabel(): String = stringResource(labelRes)

@Composable
fun CoachCause.localLabel(): String = stringResource(labelRes)

@Composable
fun GamePhase.localLabel(): String = stringResource(labelRes)

@Composable
fun MoveMark?.localName(): String = CoachTemplates.markName(this, LocalContext.current.resources)
