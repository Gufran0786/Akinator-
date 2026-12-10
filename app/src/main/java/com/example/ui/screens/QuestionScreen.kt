package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AnswerOption
import com.example.ui.theme.AnswerDontKnowColor
import com.example.ui.theme.AnswerNoColor
import com.example.ui.theme.AnswerProbablyNoColor
import com.example.ui.theme.AnswerProbablyYesColor
import com.example.ui.theme.AnswerYesColor
import com.example.ui.theme.GenieCyan
import com.example.ui.theme.GenieGold
import com.example.ui.theme.MidnightOutline
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.MidnightSurfaceHigh
import com.example.ui.util.LocalHapticController

@Composable
fun QuestionAndThinkingScreen(
    isThinking: Boolean,
    questionNumber: Int,
    question: String,
    reaction: String,
    confidence: Int,
    canUndo: Boolean,
    thinkingStatus: String,
    onAnswerSelected: (AnswerOption) -> Unit,
    onUndo: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitToHome: () -> Unit
) {
    BackHandler { onExitToHome() }

    val haptic = LocalHapticController.current
    val animatedConfidence by animateFloatAsState(
        targetValue = (confidence / 100f).coerceIn(0f, 1f),
        animationSpec = tween(320),
        label = "confidenceProgress"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.tap()
                        onExitToHome()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("exit_game_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_back_button),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = MidnightSurfaceHigh,
                    border = BorderStroke(1.dp, MidnightOutline)
                ) {
                    Text(
                        text = stringResource(R.string.question_counter_format, questionNumber),
                        style = MaterialTheme.typography.titleMedium,
                        color = GenieCyan,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            haptic.tap()
                            onUndo()
                        },
                        enabled = canUndo && !isThinking,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Undo,
                            contentDescription = stringResource(R.string.action_undo),
                            tint = if (canUndo && !isThinking) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                            }
                        )
                    }

                    IconButton(
                        onClick = {
                            haptic.tap()
                            onOpenSettings()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_settings_button),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Confidence Meter
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.confidence_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$confidence%",
                        style = MaterialTheme.typography.labelMedium,
                        color = GenieGold,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { animatedConfidence },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(CircleShape),
                    color = GenieGold,
                    trackColor = MidnightSurfaceHigh
                )
            }

            // Middle content: Genie Portrait overlapping Question Card
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val infiniteTransition = rememberInfiniteTransition(label = "genieOrb")
                    val orbPulse by infiniteTransition.animateFloat(
                        initialValue = 0.97f,
                        targetValue = 1.03f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(900, easing = FastOutSlowInEasing),
                            repeatMode = RepeatMode.Reverse
                        ),
                        label = "orbPulse"
                    )

                    Box(
                        modifier = Modifier
                            .offset(y = 26.dp)
                            .size(120.dp)
                            .scale(if (isThinking) orbPulse else 1f),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.img_genie_thinking_1796873812518),
                            contentDescription = stringResource(R.string.cd_genie_avatar),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(112.dp)
                                .clip(CircleShape)
                                .border(
                                    width = 2.5.dp,
                                    color = if (isThinking) GenieGold else GenieCyan,
                                    shape = CircleShape
                                )
                        )
                    }

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MidnightSurface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isThinking) GenieGold.copy(alpha = 0.55f) else MidnightOutline
                        ),
                        tonalElevation = 6.dp
                    ) {
                        AnimatedContent(
                            targetState = isThinking,
                            transitionSpec = {
                                fadeIn(tween(150)) togetherWith fadeOut(tween(120))
                            },
                            label = "questionCardContent"
                        ) { thinking ->
                            if (thinking) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp, start = 24.dp, end = 24.dp, bottom = 26.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(32.dp),
                                        color = GenieGold,
                                        strokeWidth = 3.dp
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = thinkingStatus,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = stringResource(R.string.thinking_subtitle),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 40.dp, start = 22.dp, end = 22.dp, bottom = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (reaction.isNotBlank()) {
                                        Surface(
                                            shape = CircleShape,
                                            color = GenieCyan.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = reaction,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = GenieCyan,
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(14.dp))
                                    }

                                    Text(
                                        text = question,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.testTag("question_text")
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            }

            // Answer buttons with crisp haptic feedback
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnswerOption.entries.forEach { option ->
                    AnswerOptionPill(
                        option = option,
                        enabled = !isThinking,
                        onClick = {
                            haptic.confirm()
                            onAnswerSelected(option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AnswerOptionPill(
    option: AnswerOption,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val accentColor = answerAccentColor(option)
    val icon = answerIcon(option)

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("answer_${option.name.lowercase()}_button"),
        shape = RoundedCornerShape(16.dp),
        color = if (enabled) accentColor.copy(alpha = 0.12f) else MidnightSurface.copy(alpha = 0.5f),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) accentColor.copy(alpha = 0.45f) else MidnightOutline.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) accentColor else accentColor.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(option.labelRes),
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun answerAccentColor(option: AnswerOption): Color = when (option) {
    AnswerOption.YES -> AnswerYesColor
    AnswerOption.PROBABLY_YES -> AnswerProbablyYesColor
    AnswerOption.DONT_KNOW -> AnswerDontKnowColor
    AnswerOption.PROBABLY_NO -> AnswerProbablyNoColor
    AnswerOption.NO -> AnswerNoColor
}

private fun answerIcon(option: AnswerOption): ImageVector = when (option) {
    AnswerOption.YES -> Icons.Rounded.CheckCircle
    AnswerOption.PROBABLY_YES -> Icons.Rounded.ThumbUp
    AnswerOption.DONT_KNOW -> Icons.AutoMirrored.Rounded.HelpOutline
    AnswerOption.PROBABLY_NO -> Icons.Rounded.ThumbDown
    AnswerOption.NO -> Icons.Rounded.Cancel
}
