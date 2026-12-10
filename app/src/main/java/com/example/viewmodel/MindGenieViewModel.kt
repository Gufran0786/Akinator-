package com.example.viewmodel

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AkinatorAiEngine
import com.example.data.AppSettings
import com.example.data.CharacterImageRepository
import com.example.data.InternetImageResult
import com.example.data.SettingsRepository
import com.example.model.AiTurnOutcome
import com.example.model.AnswerOption
import com.example.model.ApiKeyTestState
import com.example.model.CharacterGuess
import com.example.model.CharacterImageState
import com.example.model.GameCategory
import com.example.model.GameLanguage
import com.example.model.GameUiState
import com.example.model.HapticStrength
import com.example.model.QuestionEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "MindGenieViewModel"
private const val MAX_WRONG_GUESSES = 3

class MindGenieViewModel(application: Application) : AndroidViewModel(application) {

    private val aiEngine = AkinatorAiEngine()
    private val imageRepository = CharacterImageRepository()
    private val settingsRepository = SettingsRepository(application.applicationContext)

    val settings: StateFlow<AppSettings> = settingsRepository.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    private val _uiState = MutableStateFlow<GameUiState>(GameUiState.SplashLoading)
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    private val _isSettingsOpen = MutableStateFlow(false)
    val isSettingsOpen: StateFlow<Boolean> = _isSettingsOpen.asStateFlow()

    private val _apiKeyTestState = MutableStateFlow<ApiKeyTestState>(ApiKeyTestState.Idle)
    val apiKeyTestState: StateFlow<ApiKeyTestState> = _apiKeyTestState.asStateFlow()

    private var selectedCategory: GameCategory = GameCategory.ALL
    private var gamesWon: Int = 0

    private val qaHistory = mutableListOf<QuestionEntry>()
    private val wrongGuesses = mutableListOf<String>()
    private var qaCountAtLastWrongGuess: Int = -1
    private var currentQuestionText: String = ""
    private var currentReaction: String = ""
    private var currentConfidence: Int = 0
    private var currentGuess: CharacterGuess? = null
    private var cachedInternetImage: InternetImageResult? = null
    private val pendingImageCandidates = mutableListOf<InternetImageResult>()
    private var triedWebFallbackForCurrentGuess: Boolean = false

    private var activeAiJob: Job? = null
    private var activeImageJob: Job? = null
    private var modelDiscoveryJob: Job? = null

    init {
        viewModelScope.launch {
            val initialSettings = settingsRepository.settingsFlow.first()
            if (!initialSettings.skipSplash) {
                delay(650L)
            }
            if (_uiState.value is GameUiState.SplashLoading) {
                emitHomeState(initialSettings)
            }
        }
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { latest ->
                val current = _uiState.value
                if (current is GameUiState.Home) {
                    _uiState.value = current.copy(
                        selectedLanguage = latest.language,
                        usingCustomApiKey = latest.useCustomApiKey && latest.customApiKey.isNotBlank()
                    )
                }
            }
        }
    }

    private fun emitHomeState(currentSettings: AppSettings = settings.value) {
        _uiState.value = GameUiState.Home(
            selectedCategory = selectedCategory,
            selectedLanguage = currentSettings.language,
            gamesWon = gamesWon,
            usingCustomApiKey = currentSettings.useCustomApiKey && currentSettings.customApiKey.isNotBlank()
        )
    }

    fun skipSplash() {
        if (_uiState.value is GameUiState.SplashLoading) {
            emitHomeState()
        }
    }

    fun openSettings() {
        _apiKeyTestState.value = ApiKeyTestState.Idle
        _isSettingsOpen.value = true
        val current = settings.value
        if (current.customApiKey.isNotBlank() && current.availableCustomModels.isEmpty()) {
            discoverModelsSilently(current.customApiKey)
        }
    }

    fun closeSettings() {
        _isSettingsOpen.value = false
    }

    fun selectCategory(category: GameCategory) {
        selectedCategory = category
        val current = _uiState.value
        if (current is GameUiState.Home) {
            _uiState.value = current.copy(selectedCategory = category)
        }
    }

    fun selectLanguage(language: GameLanguage) {
        viewModelScope.launch {
            settingsRepository.setLanguage(language)
        }
    }

    // Settings mutations
    fun setUseCustomApiKey(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setUseCustomApiKey(enabled) }
    }

    fun saveCustomApiKey(apiKey: String) {
        viewModelScope.launch {
            settingsRepository.saveCustomApiKey(apiKey, autoEnable = true)
            _apiKeyTestState.value = ApiKeyTestState.Idle
            if (apiKey.isNotBlank()) {
                discoverModelsSilently(apiKey)
            }
        }
    }

    fun clearCustomApiKey() {
        modelDiscoveryJob?.cancel()
        viewModelScope.launch {
            settingsRepository.clearCustomApiKey()
            _apiKeyTestState.value = ApiKeyTestState.Idle
        }
    }

    fun setCustomModelName(model: String) {
        viewModelScope.launch { settingsRepository.setCustomModelName(model) }
    }

    private fun discoverModelsSilently(apiKey: String) {
        modelDiscoveryJob?.cancel()
        modelDiscoveryJob = viewModelScope.launch {
            aiEngine.fetchAvailableRestModels(apiKey).onSuccess { models ->
                if (models.isNotEmpty()) {
                    settingsRepository.setAvailableCustomModels(models)
                }
            }
        }
    }

    fun testApiKey(apiKey: String, modelName: String) {
        viewModelScope.launch {
            _apiKeyTestState.value = ApiKeyTestState.Testing
            val result = aiEngine.testUserApiKey(apiKey, modelName)
            result.fold(
                onSuccess = { outcome ->
                    if (outcome.availableModels.isNotEmpty()) {
                        settingsRepository.setAvailableCustomModels(outcome.availableModels)
                    }
                    settingsRepository.setCustomModelName(outcome.workingModel)
                    _apiKeyTestState.value = ApiKeyTestState.Success(outcome.message)
                },
                onFailure = { error ->
                    _apiKeyTestState.value = ApiKeyTestState.Failed(
                        error.localizedMessage ?: "API key test failed."
                    )
                }
            )
        }
    }

    fun setTurboMode(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setTurboMode(enabled) }
    }

    fun setAccuracyThreshold(threshold: Int) {
        viewModelScope.launch { settingsRepository.setAccuracyThreshold(threshold) }
    }

    fun setMaxQuestions(maxQuestions: Int) {
        viewModelScope.launch { settingsRepository.setMaxQuestions(maxQuestions) }
    }

    fun setHapticEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setHapticEnabled(enabled) }
    }

    fun setHapticStrength(strength: HapticStrength) {
        viewModelScope.launch { settingsRepository.setHapticStrength(strength) }
    }

    fun setAutoFetchImage(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoFetchImage(enabled) }
    }

    fun setSkipSplash(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSkipSplash(enabled) }
    }

    fun startNewGame() {
        activeAiJob?.cancel()
        activeImageJob?.cancel()
        qaHistory.clear()
        wrongGuesses.clear()
        qaCountAtLastWrongGuess = -1
        currentQuestionText = ""
        currentReaction = ""
        currentConfidence = 0
        currentGuess = null
        cachedInternetImage = null
        pendingImageCandidates.clear()
        triedWebFallbackForCurrentGuess = false
        requestNextAiTurn()
    }

    fun submitAnswer(answer: AnswerOption) {
        val current = _uiState.value
        if (current !is GameUiState.AskingQuestion) return

        qaHistory.add(
            QuestionEntry(
                number = current.questionNumber,
                question = current.question,
                answer = answer
            )
        )
        requestNextAiTurn()
    }

    fun undoLastAnswer() {
        if (qaHistory.isEmpty() || _uiState.value !is GameUiState.AskingQuestion) return
        val last = qaHistory.removeAt(qaHistory.lastIndex)
        currentQuestionText = last.question
        currentReaction = "Hold on, let's revisit that…"
        _uiState.value = GameUiState.AskingQuestion(
            questionNumber = last.number,
            question = last.question,
            reaction = currentReaction,
            confidence = currentConfidence,
            canUndo = qaHistory.isNotEmpty(),
            category = selectedCategory,
            language = settings.value.language
        )
    }

    fun confirmGuessCorrect() {
        val state = _uiState.value
        if (state !is GameUiState.GuessReveal) return
        gamesWon += 1
        _uiState.value = GameUiState.Victory(
            guess = state.guess,
            imageState = state.imageState,
            totalWins = gamesWon
        )
    }

    fun rejectGuessAndContinue() {
        val guess = currentGuess ?: return
        activeImageJob?.cancel()
        if (!wrongGuesses.contains(guess.name)) {
            wrongGuesses.add(guess.name)
        }
        qaCountAtLastWrongGuess = qaHistory.size
        currentGuess = null
        cachedInternetImage = null
        pendingImageCandidates.clear()
        triedWebFallbackForCurrentGuess = false
        currentConfidence = (currentConfidence - 20).coerceAtLeast(35)

        val maxQ = settings.value.maxQuestions
        val reachedCap = maxQ > 0 && qaHistory.size >= maxQ
        if (reachedCap || (maxQ > 0 && wrongGuesses.size >= MAX_WRONG_GUESSES)) {
            _uiState.value = GameUiState.Defeat(
                questionsAsked = qaHistory.size,
                wrongGuesses = wrongGuesses.toList(),
                canContinueGuessing = true
            )
        } else {
            requestNextAiTurn()
        }
    }

    fun continueGuessingFromDefeat() {
        if (_uiState.value !is GameUiState.Defeat) return
        qaCountAtLastWrongGuess = qaHistory.size
        requestNextAiTurn(ignoreQuestionCap = true)
    }

    fun submitCorrectCharacterFromGuess(characterName: String) {
        val trimmed = characterName.trim()
        if (trimmed.isEmpty()) return
        activeAiJob?.cancel()
        activeImageJob?.cancel()
        currentGuess?.let { guess ->
            if (!wrongGuesses.contains(guess.name)) {
                wrongGuesses.add(guess.name)
            }
        }
        currentGuess = null
        cachedInternetImage = null
        pendingImageCandidates.clear()
        triedWebFallbackForCurrentGuess = false
        viewModelScope.launch {
            settingsRepository.addLearnedCharacter(trimmed)
        }
        _uiState.value = GameUiState.Defeat(
            questionsAsked = qaHistory.size,
            wrongGuesses = wrongGuesses.toList(),
            submittedCharacter = trimmed,
            canContinueGuessing = false
        )
    }

    fun submitDefeatReveal(characterName: String) {
        val trimmed = characterName.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            settingsRepository.addLearnedCharacter(trimmed)
        }
        val current = _uiState.value
        if (current is GameUiState.Defeat) {
            _uiState.value = current.copy(
                submittedCharacter = trimmed,
                canContinueGuessing = false
            )
        }
    }

    fun generateAiPortraitForCurrentGuess() {
        val guess = currentGuess ?: return
        activeImageJob?.cancel()
        updateGuessImageState(CharacterImageState.Loading("Painting AI portrait (30–60s)…"))

        activeImageJob = viewModelScope.launch {
            try {
                val bitmap = imageRepository.generateAiPortrait(
                    characterName = guess.name,
                    subtitle = guess.subtitle,
                    imagePrompt = guess.imagePrompt
                )
                if (bitmap != null) {
                    updateGuessImageState(
                        CharacterImageState.BitmapLoaded(bitmap, "Gemini AI Portrait")
                    )
                } else {
                    updateGuessImageState(
                        CharacterImageState.Error("No portrait image was returned by the model.")
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI portrait generation timed out", e)
                updateGuessImageState(
                    CharacterImageState.Error("AI image generation timed out after 60 seconds.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI portrait generation failed", e)
                updateGuessImageState(
                    CharacterImageState.Error(
                        e.localizedMessage ?: "AI image generation failed."
                    )
                )
            }
        }
    }

    fun showInternetPhotoForCurrentGuess() {
        val guess = currentGuess ?: return
        val currentImage = (_uiState.value as? GameUiState.GuessReveal)?.imageState
        val cached = cachedInternetImage
        if (cached != null && currentImage !is CharacterImageState.Error) {
            activeImageJob?.cancel()
            updateGuessImageState(CharacterImageState.UrlLoaded(cached.url, cached.sourceLabel))
        } else {
            cachedInternetImage = null
            loadCharacterPortrait(guess, forceInternet = true)
        }
    }

    fun onImageLoadFailed(failedUrl: String) {
        val currentState = _uiState.value
        val activeUrl = when (currentState) {
            is GameUiState.GuessReveal -> (currentState.imageState as? CharacterImageState.UrlLoaded)?.url
            is GameUiState.Victory -> (currentState.imageState as? CharacterImageState.UrlLoaded)?.url
            else -> null
        }
        if (activeUrl != null && activeUrl != failedUrl) return

        pendingImageCandidates.removeAll { it.url == failedUrl }
        val next = pendingImageCandidates.removeFirstOrNull()
        if (next != null) {
            cachedInternetImage = next
            updateGuessImageState(CharacterImageState.UrlLoaded(next.url, next.sourceLabel))
            return
        }

        val guess = currentGuess
        if (guess != null && !triedWebFallbackForCurrentGuess) {
            triedWebFallbackForCurrentGuess = true
            activeImageJob?.cancel()
            updateGuessImageState(CharacterImageState.Loading("Searching web for character photo…"))
            activeImageJob = viewModelScope.launch {
                val webCandidates = imageRepository.fetchWebFallbackImages(
                    characterName = guess.name,
                    subtitle = guess.subtitle
                ).filter { it.url != failedUrl }
                if (webCandidates.isNotEmpty()) {
                    pendingImageCandidates.clear()
                    val first = webCandidates.first()
                    if (webCandidates.size > 1) {
                        pendingImageCandidates.addAll(webCandidates.drop(1))
                    }
                    cachedInternetImage = first
                    updateGuessImageState(CharacterImageState.UrlLoaded(first.url, first.sourceLabel))
                } else {
                    cachedInternetImage = null
                    updateGuessImageState(
                        CharacterImageState.Error("Could not load internet photo for ${guess.name}.")
                    )
                }
            }
        } else {
            cachedInternetImage = null
            updateGuessImageState(
                CharacterImageState.Error("Could not load portrait image.")
            )
        }
    }

    fun retryLastAiStep() {
        requestNextAiTurn()
    }

    fun returnToHome() {
        activeAiJob?.cancel()
        activeImageJob?.cancel()
        qaHistory.clear()
        wrongGuesses.clear()
        qaCountAtLastWrongGuess = -1
        currentGuess = null
        cachedInternetImage = null
        pendingImageCandidates.clear()
        triedWebFallbackForCurrentGuess = false
        emitHomeState()
    }

    private fun requestNextAiTurn(ignoreQuestionCap: Boolean = false) {
        activeAiJob?.cancel()
        val currentSettings = settings.value
        val nextQuestionNumber = qaHistory.size + 1
        val forceGuess = !ignoreQuestionCap &&
            currentSettings.maxQuestions > 0 &&
            qaHistory.size >= currentSettings.maxQuestions
        val mustAskBeforeGuess = !forceGuess &&
            qaCountAtLastWrongGuess >= 0 &&
            qaHistory.size <= qaCountAtLastWrongGuess
        val genieThinkingPhrases = listOf(
            "Reading your mind…",
            "Gazing into the crystal ball…",
            "Wait, let me think…",
            "Summoning my next hunch…",
            "Getting closer to your secret…"
        )
        val statusMsg = when {
            qaHistory.isEmpty() -> "Reading your mind…"
            mustAskBeforeGuess -> "Wait… let me look deeper!"
            forceGuess -> "I know who it is…"
            else -> genieThinkingPhrases[qaHistory.size % genieThinkingPhrases.size]
        }

        _uiState.value = GameUiState.ThinkingNext(
            questionNumber = nextQuestionNumber,
            confidence = currentConfidence,
            statusMessage = statusMsg
        )

        activeAiJob = viewModelScope.launch {
            try {
                val outcome = aiEngine.nextTurn(
                    category = selectedCategory,
                    language = currentSettings.language,
                    history = qaHistory.toList(),
                    wrongGuesses = wrongGuesses.toList(),
                    settings = currentSettings,
                    forceGuess = forceGuess,
                    mustAskBeforeGuess = mustAskBeforeGuess,
                    onModelsDiscovered = { discovered ->
                        if (discovered.isNotEmpty()) {
                            viewModelScope.launch {
                                settingsRepository.setAvailableCustomModels(discovered)
                            }
                        }
                    }
                )

                when (outcome) {
                    is AiTurnOutcome.AskQuestion -> {
                        currentQuestionText = outcome.question
                        currentReaction = outcome.reaction
                        currentConfidence = outcome.confidence
                        _uiState.value = GameUiState.AskingQuestion(
                            questionNumber = nextQuestionNumber,
                            question = outcome.question,
                            reaction = outcome.reaction,
                            confidence = outcome.confidence,
                            canUndo = qaHistory.isNotEmpty(),
                            category = selectedCategory,
                            language = currentSettings.language
                        )
                    }
                    is AiTurnOutcome.MakeGuess -> {
                        currentGuess = outcome.guess
                        currentReaction = outcome.reaction
                        currentConfidence = outcome.guess.confidence
                        cachedInternetImage = null
                        pendingImageCandidates.clear()
                        triedWebFallbackForCurrentGuess = false
                        val autoLoad = currentSettings.autoFetchImage
                        _uiState.value = GameUiState.GuessReveal(
                            guess = outcome.guess,
                            reaction = outcome.reaction,
                            imageState = if (autoLoad) {
                                CharacterImageState.Loading("Fetching character photo from internet…")
                            } else {
                                CharacterImageState.Idle
                            },
                            hasInternetFallback = false
                        )
                        if (autoLoad) {
                            loadCharacterPortrait(outcome.guess, forceInternet = false)
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI turn timed out after fallback", e)
                _uiState.value = GameUiState.Error(
                    message = "The Genie took too long to respond. Please check your connection and try again.",
                    canRetryLastStep = true
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI turn failed", e)
                val rawMessage = e.localizedMessage ?: "Failed to reach MindGenie AI."
                val friendlyMessage = if ("app check" in rawMessage.lowercase() && !currentSettings.useCustomApiKey) {
                    "Built-in Firebase AI requires Play Store verification. Open Settings to paste your free Gemini API key!"
                } else {
                    rawMessage
                }
                _uiState.value = GameUiState.Error(
                    message = friendlyMessage,
                    canRetryLastStep = true
                )
            }
        }
    }

    private fun loadCharacterPortrait(guess: CharacterGuess, forceInternet: Boolean) {
        activeImageJob?.cancel()
        pendingImageCandidates.clear()
        triedWebFallbackForCurrentGuess = false
        updateGuessImageState(CharacterImageState.Loading("Fetching character photo from internet…"))
        activeImageJob = viewModelScope.launch {
            val internetResults = imageRepository.fetchInternetCharacterImages(
                wikipediaTitle = guess.wikipediaTitle,
                characterName = guess.name,
                subtitle = guess.subtitle
            )
            val first = internetResults.firstOrNull()
            if (first != null) {
                if (internetResults.size > 1) {
                    pendingImageCandidates.addAll(internetResults.drop(1))
                }
                cachedInternetImage = first
                val current = _uiState.value
                if (current is GameUiState.GuessReveal) {
                    _uiState.value = current.copy(
                        imageState = CharacterImageState.UrlLoaded(
                            url = first.url,
                            sourceLabel = first.sourceLabel
                        ),
                        hasInternetFallback = true
                    )
                }
            } else {
                val usingCustomKey = settings.value.useCustomApiKey && settings.value.customApiKey.isNotBlank()
                if (!forceInternet && !usingCustomKey) {
                    generateAiPortraitForCurrentGuess()
                } else {
                    updateGuessImageState(
                        CharacterImageState.Error("No internet portrait found for ${guess.name}.")
                    )
                }
            }
        }
    }

    private fun updateGuessImageState(newImageState: CharacterImageState) {
        val current = _uiState.value
        if (current is GameUiState.GuessReveal) {
            _uiState.value = current.copy(
                imageState = newImageState,
                hasInternetFallback = cachedInternetImage != null || newImageState is CharacterImageState.Error
            )
        } else if (current is GameUiState.Victory) {
            _uiState.value = current.copy(imageState = newImageState)
        }
    }
}
