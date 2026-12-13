package com.onebitmonochrome.blacksbbox.dialog

import android.content.Context
import android.widget.EditText
import androidx.appcompat.app.AlertDialog

/**
 * Small stand-in for com.afollestad.material-dialogs 3.x on AlertDialog: the library has the same Maven
 * coordinates as the 0.9.6 version :amaze needs, so both cannot be in one APK.
 */
class MaterialDialog(private val context: Context) {

    private val builder = AlertDialog.Builder(context)
    private var field: EditText? = null
    private var onInput: ((MaterialDialog, CharSequence) -> Unit)? = null

    private fun text(res: Int?, text: CharSequence?): CharSequence? = text ?: res?.let { context.getString(it) }

    fun title(res: Int? = null, text: CharSequence? = null) {
        builder.setTitle(text(res, text))
    }

    fun message(res: Int? = null, text: CharSequence? = null) {
        builder.setMessage(text(res, text))
    }

    fun input(hintRes: Int? = null, prefill: CharSequence? = null, callback: (MaterialDialog, CharSequence) -> Unit) {
        val edit = EditText(context)
        if (hintRes != null) edit.setHint(hintRes)
        if (prefill != null) edit.setText(prefill)
        field = edit
        onInput = callback
        builder.setView(edit)
    }

    fun positiveButton(res: Int? = null, text: CharSequence? = null, click: ((MaterialDialog) -> Unit)? = null) {
        builder.setPositiveButton(text(res, text)) { _, _ ->
            field?.let { onInput?.invoke(this, it.text.toString()) }
            click?.invoke(this)
        }
    }

    fun negativeButton(res: Int? = null, text: CharSequence? = null, click: ((MaterialDialog) -> Unit)? = null) {
        builder.setNegativeButton(text(res, text)) { _, _ -> click?.invoke(this) }
    }

    fun neutralButton(res: Int? = null, text: CharSequence? = null, click: ((MaterialDialog) -> Unit)? = null) {
        builder.setNeutralButton(text(res, text)) { _, _ -> click?.invoke(this) }
    }

    fun cancelable(value: Boolean) {
        builder.setCancelable(value)
    }

    fun show(block: MaterialDialog.() -> Unit): MaterialDialog {
        block()
        builder.show()
        return this
    }
}
