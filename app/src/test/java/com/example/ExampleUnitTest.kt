package com.example

import com.example.data.DEFAULT_CUSTOM_GEMINI_MODEL
import com.example.data.normalizeGeminiModelId
import org.junit.Assert.*
import org.junit.Test

/**
 * Example local unit test, which will execute on the development machine (host).
 *
 * See [testing documentation](http://d.android.com/tools/testing).
 */
class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun deprecatedCustomGeminiModelsUpgradeCleanly() {
    assertEquals(DEFAULT_CUSTOM_GEMINI_MODEL, normalizeGeminiModelId("gemini-2.0-flash"))
    assertEquals(DEFAULT_CUSTOM_GEMINI_MODEL, normalizeGeminiModelId("models/gemini-2.0-flash"))
    assertEquals(DEFAULT_CUSTOM_GEMINI_MODEL, normalizeGeminiModelId("gemini-1.5-flash"))
    assertEquals(DEFAULT_CUSTOM_GEMINI_MODEL, normalizeGeminiModelId("gemini-pro"))
    assertEquals(DEFAULT_CUSTOM_GEMINI_MODEL, normalizeGeminiModelId(""))
    assertEquals("gemini-2.5-flash", normalizeGeminiModelId("gemini-2.5-flash"))
    assertEquals("gemini-2.5-flash-lite", normalizeGeminiModelId("gemini-2.5-flash-lite"))
    assertEquals("gemini-2.5-pro", normalizeGeminiModelId("gemini-2.5-pro"))
    assertEquals("gemini-3.8-flash", normalizeGeminiModelId("gemini-3.8-flash"))
  }
}
