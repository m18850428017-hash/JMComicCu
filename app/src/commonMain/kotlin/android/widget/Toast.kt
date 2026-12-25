package android.widget

import com.jmcomiccu.platform.AppContext
import com.jmcomiccu.platform.AppEnvironment

/** iOS replacement for Android's Toast, backed by a transient overlay label. */
class Toast private constructor(private val message: CharSequence) {
    fun show() {
        AppEnvironment.toast(message.toString())
    }

    companion object {
        const val LENGTH_SHORT: Int = 0
        const val LENGTH_LONG: Int = 1

        fun makeText(context: AppContext, text: CharSequence, duration: Int): Toast = Toast(text)
    }
}
