package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppSettings
import com.example.data.CUSTOM_GEMINI_MODEL_PRESETS
import com.example.model.ApiKeyTestState
import com.example.model.GameLanguage
import com.example.model.HapticStrength
import com.example.ui.theme.AnswerYesColor
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.GenieCyan
import com.example.ui.theme.GenieGold
import com.example.ui.theme.GenieViolet
import com.example.ui.theme.MidnightOutline
import com.example.ui.theme.MidnightSurface
import com.example.ui.theme.MidnightSurfaceHigh
import com.example.ui.util.LocalHapticController
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    apiKeyTestState: ApiKeyTestState,
    onSetUseCustomApiKey: (Boolean) -> Unit,
    onSaveCustomApiKey: (String) -> Unit,
    onClearCustomApiKey: () -> Unit,
    onSetCustomModelName: (String) -> Unit,
    onTestApiKey: (String, String) -> Unit,
    onSetTurboMode: (Boolean) -> Unit,
    onSetAccuracyThreshold: (Int) -> Unit,
    onSetMaxQuestions: (Int) -> Unit,
    onSetLanguage: (GameLanguage) -> Unit,
    onSetHapticEnabled: (Boolean) -> Unit,
    onSetHapticStrength: (HapticStrength) -> Unit,
    onSetAutoFetchImage: (Boolean) -> Unit,
    onSetSkipSplash: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val haptic = LocalHapticController.current
    var apiKeyInput by rememberSaveable { mutableStateOf(settings.customApiKey) }
    var showApiKey by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(settings.customApiKey) {
        if (apiKeyInput.isEmpty() && settings.customApiKey.isNotEmpty()) {
            apiKeyInput = settings.customApiKey
        }
    }

    val modelPresets = remember(settings.availableCustomModels, settings.customModelName) {
        val base = settings.availableCustomModels.ifEmpty { CUSTOM_GEMINI_MODEL_PRESETS }
        if (settings.customModelName.isNotBlank() && settings.customModelName !in base) {
            listOf(settings.customModelName) + base
        } else {
            base
        }
    }
    val questionLimits = remember { listOf(0, 25, 35, 50) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        haptic.tap()
                        onBack()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.cd_back_button),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 1. AI Engine & API Key Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_api_section),
                icon = Icons.Rounded.Key,
                accentColor = GenieGold
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_use_custom_key),
                    subtitle = stringResource(R.string.settings_use_custom_key_desc),
                    checked = settings.useCustomApiKey,
                    onCheckedChange = {
                        haptic.tap()
                        onSetUseCustomApiKey(it)
                    },
                    testTag = "use_custom_api_key_switch"
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = { Text(stringResource(R.string.settings_api_key_label)) },
                    placeholder = { Text(stringResource(R.string.settings_api_key_hint)) },
                    singleLine = true,
                    visualTransformation = if (showApiKey) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                haptic.tap()
                                showApiKey = !showApiKey
                            }
                        ) {
                            Icon(
                                imageVector = if (showApiKey) {
                                    Icons.Rounded.VisibilityOff
                                } else {
                                    Icons.Rounded.Visibility
                                },
                                contentDescription = stringResource(R.string.cd_toggle_key_visibility)
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_api_key_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = GenieGold,
                        unfocusedBorderColor = MidnightOutline
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = if (settings.availableCustomModels.isNotEmpty()) {
                        "Gemini Model (${settings.availableCustomModels.size} live models ready · auto-failover)"
                    } else {
                        "Gemini Model (Custom Key · auto-failover if busy)"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    modelPresets.forEach { modelId ->
                        val selected = settings.customModelName == modelId
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.tap()
                                onSetCustomModelName(modelId)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = { Text(modelId) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightSurfaceHigh,
                                selectedContainerColor = GenieGold.copy(alpha = 0.2f),
                                selectedLabelColor = GenieGold
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            haptic.confirm()
                            onSaveCustomApiKey(apiKeyInput)
                        },
                        enabled = apiKeyInput.isNotBlank(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_api_key_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GenieGold,
                            contentColor = Color(0xFF281900)
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.settings_api_save),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            haptic.tap()
                            onTestApiKey(apiKeyInput, settings.customModelName)
                        },
                        enabled = apiKeyInput.isNotBlank() && apiKeyTestState !is ApiKeyTestState.Testing,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("test_api_key_button"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, GenieCyan.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = GenieCyan)
                    ) {
                        if (apiKeyTestState is ApiKeyTestState.Testing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = GenieCyan,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.settings_api_test))
                    }

                    if (settings.customApiKey.isNotEmpty()) {
                        IconButton(
                            onClick = {
                                haptic.tap()
                                apiKeyInput = ""
                                onClearCustomApiKey()
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_api_key_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.settings_api_clear),
                                tint = ErrorCoral
                            )
                        }
                    }
                }

                when (apiKeyTestState) {
                    is ApiKeyTestState.Success -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        StatusBanner(
                            text = apiKeyTestState.message,
                            color = AnswerYesColor,
                            icon = Icons.Rounded.CheckCircle
                        )
                    }
                    is ApiKeyTestState.Failed -> {
                        Spacer(modifier = Modifier.height(10.dp))
                        StatusBanner(
                            text = apiKeyTestState.message,
                            color = ErrorCoral,
                            icon = Icons.Rounded.ErrorOutline
                        )
                    }
                    else -> Unit
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2. Gameplay & Accuracy Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_gameplay_section),
                icon = Icons.Rounded.Speed,
                accentColor = GenieCyan
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_turbo_mode),
                    subtitle = stringResource(R.string.settings_turbo_mode_desc),
                    checked = settings.turboMode,
                    onCheckedChange = {
                        haptic.tap()
                        onSetTurboMode(it)
                    },
                    testTag = "turbo_mode_switch"
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_accuracy_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = GenieCyan.copy(alpha = 0.16f)
                    ) {
                        val badgeLabel = if (settings.accuracyThreshold >= 96) {
                            "${settings.accuracyThreshold}% · Full"
                        } else {
                            "${settings.accuracyThreshold}%"
                        }
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = GenieCyan,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
                Slider(
                    value = settings.accuracyThreshold.toFloat(),
                    onValueChange = { onSetAccuracyThreshold(it.roundToInt()) },
                    onValueChangeFinished = { haptic.tap() },
                    valueRange = 85f..100f,
                    steps = 14,
                    colors = SliderDefaults.colors(
                        thumbColor = GenieCyan,
                        activeTrackColor = GenieCyan,
                        inactiveTrackColor = MidnightSurfaceHigh
                    ),
                    modifier = Modifier.testTag("accuracy_slider")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = stringResource(R.string.settings_max_questions_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    questionLimits.forEach { limit ->
                        val selected = settings.maxQuestions == limit
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.tap()
                                onSetMaxQuestions(limit)
                            },
                            modifier = Modifier.heightIn(min = 48.dp),
                            label = {
                                Text(
                                    text = if (limit == 0) "Unlimited" else "$limit Qs",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightSurfaceHigh,
                                selectedContainerColor = GenieCyan.copy(alpha = 0.2f),
                                selectedLabelColor = GenieCyan
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = null,
                        tint = GenieViolet,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.home_language_label),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GameLanguage.entries.forEach { lang ->
                        val selected = settings.language == lang
                        FilterChip(
                            selected = selected,
                            onClick = {
                                haptic.tap()
                                onSetLanguage(lang)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            label = { Text(lang.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = MidnightSurfaceHigh,
                                selectedContainerColor = GenieViolet.copy(alpha = 0.22f),
                                selectedLabelColor = GenieViolet
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 3. Feedback & Display Section
            SettingsSectionCard(
                title = stringResource(R.string.settings_experience_section),
                icon = Icons.Rounded.Vibration,
                accentColor = GenieViolet
            ) {
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_haptic_label),
                    subtitle = stringResource(R.string.settings_haptic_desc),
                    checked = settings.hapticEnabled,
                    onCheckedChange = { enabled ->
                        onSetHapticEnabled(enabled)
                        if (enabled) haptic.confirm()
                    },
                    testTag = "haptic_switch"
                )

                if (settings.hapticEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.settings_haptic_strength),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HapticStrength.entries.forEach { strength ->
                            val selected = settings.hapticStrength == strength
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onSetHapticStrength(strength)
                                    haptic.confirm()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp),
                                label = { Text(strength.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MidnightSurfaceHigh,
                                    selectedContainerColor = GenieViolet.copy(alpha = 0.22f),
                                    selectedLabelColor = GenieViolet
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_image_label),
                    subtitle = stringResource(R.string.settings_auto_image_desc),
                    checked = settings.autoFetchImage,
                    onCheckedChange = {
                        haptic.tap()
                        onSetAutoFetchImage(it)
                    },
                    testTag = "auto_image_switch"
                )

                Spacer(modifier = Modifier.height(14.dp))

                SettingsSwitchRow(
                    title = stringResource(R.string.settings_skip_splash_label),
                    subtitle = stringResource(R.string.settings_skip_splash_desc),
                    checked = settings.skipSplash,
                    onCheckedChange = {
                        haptic.tap()
                        onSetSkipSplash(it)
                    },
                    testTag = "skip_splash_switch"
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MidnightSurface,
        border = BorderStroke(1.dp, MidnightOutline),
        tonalElevation = 4.dp
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF042229),
                checkedTrackColor = GenieCyan,
                uncheckedTrackColor = MidnightSurfaceHigh
            )
        )
    }
}

@Composable
private fun StatusBanner(
    text: String,
    color: Color,
    icon: ImageVector
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = color
            )
        }
    }
}
