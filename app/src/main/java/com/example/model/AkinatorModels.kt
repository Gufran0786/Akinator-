package com.example.model

import android.graphics.Bitmap
import androidx.annotation.StringRes
import com.example.R

enum class AnswerOption(@StringRes val labelRes: Int, val aiValue: String) {
    YES(R.string.answer_yes, "Yes"),
    PROBABLY_YES(R.string.answer_probably_yes, "Probably Yes"),
    DONT_KNOW(R.string.answer_dont_know, "I don't know / Not sure"),
    PROBABLY_NO(R.string.answer_probably_no, "Probably No"),
    NO(R.string.answer_no, "No")
}

enum class HapticStrength(val label: String) {
    LIGHT("Light"),
    MEDIUM("Medium"),
    STRONG("Strong")
}

enum class GameCategory(val id: String, val label: String, val promptHint: String) {
    ALL("all", "Any Character", "any real person or fictional character from anywhere in the world"),
    MOVIES_TV("movies", "Movies & TV", "a character from movies, TV shows, or web series"),
    ANIME("anime", "Anime & Manga", "an anime, manga, or Japanese animation character"),
    REAL_PEOPLE("real", "Real People", "a real-world famous person (celebrity, athlete, scientist, creator, leader)"),
    GAMES("games", "Video Games", "a character from a video game"),
    MYTH_HISTORY("myth", "Myth & History", "a mythological figure or historical personality")
}

enum class GameLanguage(val label: String, val instruction: String) {
    ENGLISH(
        "English",
        "Speak strictly like the classic Akinator genie: short, personal, playful yes/no questions starting with 'Is your character...' or 'Does your character...' (never stiff or robotic AI phrasing)."
    ),
    HINGLISH(
        "Hinglish",
        "Speak strictly like a Desi Akinator genie in natural everyday Hinglish: punchy yes/no questions using 'Kya aapka character...' or 'Kya aapke character ke...' (e.g. 'Kya aapka character ladki hai?', 'Kya aapke character ke paas superpower hai?'). Write genieReaction in playful Hinglish too."
    ),
    HINDI(
        "हिन्दी",
        "Speak strictly like the Akinator genie in natural conversational Hindi (Devanagari): punchy yes/no questions using 'क्या आपका किरदार...' or 'क्या आपके किरदार के...' (e.g. 'क्या आपका किरदार असल ज़िंदगी में मौजूद है?'). Write genieReaction in playful Hindi too."
    )
}

data class QuestionEntry(
    val number: Int,
    val question: String,
    val answer: AnswerOption? = null
)

data class CharacterGuess(
    val name: String,
    val subtitle: String,
    val description: String,
    val wikipediaTitle: String,
    val imagePrompt: String,
    val confidence: Int,
    val questionsAsked: Int
)

sealed interface AiTurnOutcome {
    data class AskQuestion(
        val question: String,
        val confidence: Int,
        val reaction: String
    ) : AiTurnOutcome

    data class MakeGuess(
        val guess: CharacterGuess,
        val reaction: String
    ) : AiTurnOutcome
}

sealed interface CharacterImageState {
    data object Idle : CharacterImageState
    data class Loading(val statusText: String) : CharacterImageState
    data class UrlLoaded(val url: String, val sourceLabel: String) : CharacterImageState
    data class BitmapLoaded(val bitmap: Bitmap, val sourceLabel: String) : CharacterImageState
    data class Error(val message: String) : CharacterImageState
}

sealed interface ApiKeyTestState {
    data object Idle : ApiKeyTestState
    data object Testing : ApiKeyTestState
    data class Success(val message: String) : ApiKeyTestState
    data class Failed(val message: String) : ApiKeyTestState
}

sealed interface GameUiState {
    data object SplashLoading : GameUiState
    data class Home(
        val selectedCategory: GameCategory = GameCategory.ALL,
        val selectedLanguage: GameLanguage = GameLanguage.ENGLISH,
        val gamesWon: Int = 0,
        val usingCustomApiKey: Boolean = false
    ) : GameUiState

    data class AskingQuestion(
        val questionNumber: Int,
        val question: String,
        val reaction: String,
        val confidence: Int,
        val canUndo: Boolean,
        val category: GameCategory,
        val language: GameLanguage
    ) : GameUiState

    data class ThinkingNext(
        val questionNumber: Int,
        val confidence: Int,
        val statusMessage: String
    ) : GameUiState

    data class GuessReveal(
        val guess: CharacterGuess,
        val reaction: String,
        val imageState: CharacterImageState,
        val hasInternetFallback: Boolean
    ) : GameUiState

    data class Victory(
        val guess: CharacterGuess,
        val imageState: CharacterImageState,
        val totalWins: Int
    ) : GameUiState

    data class Defeat(
        val questionsAsked: Int,
        val wrongGuesses: List<String>,
        val submittedCharacter: String? = null,
        val canContinueGuessing: Boolean = false
    ) : GameUiState

    data class Error(
        val message: String,
        val canRetryLastStep: Boolean
    ) : GameUiState
}
