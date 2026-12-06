package com.coderGtm.yantra.terminal

import android.annotation.SuppressLint
import android.content.Context
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

object ImeBufferHelper {

    /**
     * Mandatory v11.1.0 third-party IME buffer clear sequence.
     * Flushes active composing spans on SwiftKey, Gboard, and FlorisBoard cleanly on submit.
     */
    fun clearComposingBuffer(editText: EditText, imm: InputMethodManager?) {
        val editable = editText.editableText
        editable.clear()
        BaseInputConnection.removeComposingSpans(editable)
        imm?.restartInput(editText)
    }

    @SuppressLint("WrongConstant", "PrivateApi")
    fun expandNotificationShade(context: Context): Boolean {
        return try {
            val statusBarService = context.getSystemService("statusbar") ?: return false
            val statusBarManager = Class.forName("android.app.StatusBarManager")
            val expandMethod = statusBarManager.getMethod("expandNotificationsPanel")
            expandMethod.invoke(statusBarService)
            true
        } catch (_: Exception) {
            false
        }
    }
}
