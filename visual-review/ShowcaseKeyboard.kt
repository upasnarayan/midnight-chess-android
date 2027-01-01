package io.github.upasnarayan.midnightchess

import android.inputmethodservice.InputMethodService

// Capture-only IME: show the app's settings without emulator keyboard promotions.
class ShowcaseKeyboard : InputMethodService() {
    override fun onEvaluateInputViewShown() = false
    override fun onEvaluateFullscreenMode() = false
}
