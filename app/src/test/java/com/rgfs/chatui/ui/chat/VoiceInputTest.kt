package com.rgfs.chatui.ui.chat

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.robolectric.shadows.ShadowSpeechRecognizer
import org.junit.runner.RunWith

/** A phone with no speech service, like the de-Googled ones: the fallbacks, in order. */
@RunWith(AndroidJUnit4::class)
class VoiceInputTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Before fun noSpeechService() = ShadowSpeechRecognizer.setIsOnDeviceRecognitionAvailable(false)

    @After fun reset() = ShadowSpeechRecognizer.reset()

    @Test fun speechAppIsAskedFirst_andItsWordsAreUsed() {
        val voice = VoiceInput(context)
        var opened: Intent? = null
        val heard = mutableListOf<String>()
        voice.openSpeechApp = { opened = it; true }
        voice.transcriber = { error("the model is the last resort") }
        voice.onResult = { heard += it }
        voice.start()
        assertEquals(RecognizerIntent.ACTION_RECOGNIZE_SPEECH, opened?.action)
        assertTrue(voice.listening)
        voice.speechAppResult("what time is it")
        assertFalse(voice.listening)
        assertEquals(listOf("what time is it"), heard)
    }

    @Test fun closingTheSpeechAppCancels() {
        val voice = VoiceInput(context)
        var cancelled = false
        voice.openSpeechApp = { true }
        voice.onCancel = { cancelled = true }
        voice.onResult = { error("nothing was said") }
        voice.start()
        voice.speechAppResult(null)
        assertTrue(cancelled)
        assertFalse(voice.listening)
    }

    @Test fun withNothingAtAll_saysWhatToInstall() {
        val voice = VoiceInput(context)
        val errors = mutableListOf<String>()
        voice.onError = { errors += it }
        voice.start()
        assertTrue(errors.single(), "FUTO Voice Input" in errors.single())
        assertFalse(voice.listening)
        voice.destroy()
    }
}
