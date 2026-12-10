package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.model.GameUiState
import com.example.ui.screens.CosmicBackdrop
import com.example.ui.screens.DefeatScreen
import com.example.ui.screens.GameErrorScreen
import com.example.ui.screens.GuessRevealScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.QuestionAndThinkingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashLoadingScreen
import com.example.ui.screens.VictoryScreen
import com.example.ui.theme.MindGenieTheme
import com.example.ui.util.LocalHapticController
import com.example.ui.util.rememberHapticController
import com.example.viewmodel.MindGenieViewModel

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        configureAppCheck(this, intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModel creation
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            MindGenieTheme {
                val viewModel: MindGenieViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val isSettingsOpen by viewModel.isSettingsOpen.collectAsStateWithLifecycle()
                val apiKeyTestState by viewModel.apiKeyTestState.collectAsStateWithLifecycle()

                val hapticController = rememberHapticController(
                    enabled = settings.hapticEnabled,
                    strength = settings.hapticStrength
                )

                CompositionLocalProvider(LocalHapticController provides hapticController) {
                    CosmicBackdrop {
                        if (isSettingsOpen) {
                            SettingsScreen(
                                settings = settings,
                                apiKeyTestState = apiKeyTestState,
                                onSetUseCustomApiKey = viewModel::setUseCustomApiKey,
                                onSaveCustomApiKey = viewModel::saveCustomApiKey,
                                onClearCustomApiKey = viewModel::clearCustomApiKey,
                                onSetCustomModelName = viewModel::setCustomModelName,
                                onTestApiKey = viewModel::testApiKey,
                                onSetTurboMode = viewModel::setTurboMode,
                                onSetAccuracyThreshold = viewModel::setAccuracyThreshold,
                                onSetMaxQuestions = viewModel::setMaxQuestions,
                                onSetLanguage = viewModel::selectLanguage,
                                onSetHapticEnabled = viewModel::setHapticEnabled,
                                onSetHapticStrength = viewModel::setHapticStrength,
                                onSetAutoFetchImage = viewModel::setAutoFetchImage,
                                onSetSkipSplash = viewModel::setSkipSplash,
                                onBack = viewModel::closeSettings
                            )
                        } else {
                            AnimatedContent(
                                targetState = uiState,
                                transitionSpec = {
                                    fadeIn(tween(170)) togetherWith fadeOut(tween(130))
                                },
                                contentKey = { state -> state::class },
                                label = "mindGenieRoot"
                            ) { state ->
                                when (state) {
                                    is GameUiState.SplashLoading -> {
                                        SplashLoadingScreen(
                                            onSkip = viewModel::skipSplash
                                        )
                                    }

                                    is GameUiState.Home -> {
                                        HomeScreen(
                                            selectedCategory = state.selectedCategory,
                                            selectedLanguage = state.selectedLanguage,
                                            gamesWon = state.gamesWon,
                                            usingCustomApiKey = state.usingCustomApiKey,
                                            onSelectCategory = viewModel::selectCategory,
                                            onSelectLanguage = viewModel::selectLanguage,
                                            onOpenSettings = viewModel::openSettings,
                                            onStartGame = viewModel::startNewGame
                                        )
                                    }

                                    is GameUiState.AskingQuestion -> {
                                        QuestionAndThinkingScreen(
                                            isThinking = false,
                                            questionNumber = state.questionNumber,
                                            question = state.question,
                                            reaction = state.reaction,
                                            confidence = state.confidence,
                                            canUndo = state.canUndo,
                                            thinkingStatus = "",
                                            onAnswerSelected = viewModel::submitAnswer,
                                            onUndo = viewModel::undoLastAnswer,
                                            onOpenSettings = viewModel::openSettings,
                                            onExitToHome = viewModel::returnToHome
                                        )
                                    }

                                    is GameUiState.ThinkingNext -> {
                                        QuestionAndThinkingScreen(
                                            isThinking = true,
                                            questionNumber = state.questionNumber,
                                            question = "",
                                            reaction = "",
                                            confidence = state.confidence,
                                            canUndo = false,
                                            thinkingStatus = state.statusMessage,
                                            onAnswerSelected = {},
                                            onUndo = {},
                                            onOpenSettings = viewModel::openSettings,
                                            onExitToHome = viewModel::returnToHome
                                        )
                                    }

                                    is GameUiState.GuessReveal -> {
                                        GuessRevealScreen(
                                            guess = state.guess,
                                            reaction = state.reaction,
                                            imageState = state.imageState,
                                            hasInternetFallback = state.hasInternetFallback,
                                            onConfirmGuess = viewModel::confirmGuessCorrect,
                                            onRejectGuess = viewModel::rejectGuessAndContinue,
                                            onSubmitCorrectCharacter = viewModel::submitCorrectCharacterFromGuess,
                                            onGenerateAiPortrait = viewModel::generateAiPortraitForCurrentGuess,
                                            onShowInternetPhoto = viewModel::showInternetPhotoForCurrentGuess,
                                            onImageLoadError = viewModel::onImageLoadFailed,
                                            onExitToHome = viewModel::returnToHome
                                        )
                                    }

                                    is GameUiState.Victory -> {
                                        VictoryScreen(
                                            guess = state.guess,
                                            imageState = state.imageState,
                                            totalWins = state.totalWins,
                                            onPlayAgain = viewModel::startNewGame,
                                            onImageLoadError = viewModel::onImageLoadFailed,
                                            onBackHome = viewModel::returnToHome
                                        )
                                    }

                                    is GameUiState.Defeat -> {
                                        DefeatScreen(
                                            questionsAsked = state.questionsAsked,
                                            wrongGuesses = state.wrongGuesses,
                                            submittedCharacter = state.submittedCharacter,
                                            canContinueGuessing = state.canContinueGuessing,
                                            onContinueGuessing = viewModel::continueGuessingFromDefeat,
                                            onSubmitCharacter = viewModel::submitDefeatReveal,
                                            onPlayAgain = viewModel::startNewGame,
                                            onBackHome = viewModel::returnToHome
                                        )
                                    }

                                    is GameUiState.Error -> {
                                        GameErrorScreen(
                                            message = state.message,
                                            canRetry = state.canRetryLastStep,
                                            onRetry = viewModel::retryLastAiStep,
                                            onOpenSettings = viewModel::openSettings,
                                            onBackHome = viewModel::returnToHome
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
