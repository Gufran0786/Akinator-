package com.example

import com.example.ai.NameQuestionGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NameQuestionGuardTest {

    @Test
    fun blocksDirectCharacterNameQuestionsAcrossLanguages() {
        val blockedQuestions = listOf(
            "Kya ye Naruto hai",
            "Kya ye Naruto hai?",
            "Kya yeh Virat Kohli hain?",
            "Kya ye character Iron Man hai?",
            "Kya aapka character Dhoni hai?",
            "Kya aap Goku ke baare mein soch rahe hain?",
            "Kya unka naam MS Dhoni hai?",
            "Is this Naruto?",
            "Is this Iron Man?",
            "Is your character Spider-Man?",
            "Is your character Naruto?",
            "Are you thinking of Virat Kohli?",
            "Could it be Harry Potter?",
            "क्या यह नारुतो है?",
            "क्या ये विराट कोहली हैं?",
            "क्या आप आयरन मैन के बारे में सोच रहे हैं?",
            "क्या इनका नाम धोनी है?",
            "Naruto?"
        )

        blockedQuestions.forEach { question ->
            assertTrue(
                "Expected direct name question to be blocked: $question",
                NameQuestionGuard.looksLikeDirectNameQuestion(question)
            )
        }
    }

    @Test
    fun blocksQuestionMatchingProposedGuessName() {
        assertTrue(
            NameQuestionGuard.looksLikeDirectNameQuestion(
                question = "Kya aapka guess Dhoni hai?",
                guessName = "MS Dhoni"
            )
        )
        assertTrue(
            NameQuestionGuard.looksLikeDirectNameQuestion(
                question = "Could the answer be Goku?",
                guessName = "Goku"
            )
        )
    }

    @Test
    fun allowsTraitAttributeFranchiseAndActionQuestions() {
        val allowedQuestions = listOf(
            "Kya ye ek ninja hai?",
            "Kya ye character real insaan hai?",
            "Kya ye anime character hai?",
            "Kya aapka character ladki hai?",
            "Kya aapka character bahut ameer hai?",
            "Kya aapka character YouTube par famous hai?",
            "Kya ye Naruto anime se hai?",
            "Kya ye rasengan use karta hai?",
            "Kya ye cricket khelta hai?",
            "Kya ye Vegeta ki tarah ladta hai?",
            "Does this character have orange hair?",
            "Is your character very rich?",
            "Is your character married?",
            "Is your character evil?",
            "Is your character female?",
            "Is this character from the Naruto universe?",
            "Is he a famous Indian cricketer?",
            "Is she the main protagonist?",
            "क्या आपका किरदार शादीशुदा है?",
            "क्या यह एक भारतीय क्रिकेटर हैं?",
            "क्या यह असली इंसान है?"
        )

        allowedQuestions.forEach { question ->
            assertFalse(
                "Expected trait/attribute question to be allowed: $question",
                NameQuestionGuard.looksLikeDirectNameQuestion(
                    question = question,
                    guessName = if ("Naruto" in question) "Naruto Uzumaki" else null
                )
            )
        }
    }
}
