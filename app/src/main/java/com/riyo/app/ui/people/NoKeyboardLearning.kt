package com.riyo.app.ui.people

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession

/**
 * Signed RIO Amendment B, labels part, clause (7) (XD-16), and the owner's Q-B1 ("Yes, the note too"): the text fields inside
 * [content] ask the keyboard not to learn what is typed (EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING). It is a request: a
 * keyboard may ignore it, and the screen says so (RioLabelWords.KEYBOARD). Nothing is stored and no setting exists for it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun NoKeyboardLearning(content: @Composable () -> Unit) {
    val interceptor = remember {
        object : PlatformTextInputInterceptor {
            override suspend fun interceptStartInputMethod(request: PlatformTextInputMethodRequest, nextHandler: PlatformTextInputSession): Nothing =
                nextHandler.startInputMethod(NoKeyboardLearningRequest.wrap(request))
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}

/** Pure, so the flag can be tested without a screen. */
internal object NoKeyboardLearningRequest {
    /** The field fills [EditorInfo] first (its own keyboard options); the no-learning flag is then added, never removed. */
    fun wrap(request: PlatformTextInputMethodRequest): PlatformTextInputMethodRequest = object : PlatformTextInputMethodRequest {
        override fun createInputConnection(outAttributes: EditorInfo): InputConnection =
            request.createInputConnection(outAttributes).also { apply(outAttributes) }
    }

    fun apply(info: EditorInfo) { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
}
