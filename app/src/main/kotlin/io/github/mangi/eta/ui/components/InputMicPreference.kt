package io.github.mangi.eta.ui.components

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 输入框麦克风的显示开关。
 *
 * 与 [io.github.mangi.eta.data.model.SpeechSettings.recognitionEnabled] 是两件事：
 * 那个是「语音识别能力是否启用」，这个是「输入栏要不要摆出麦克风入口」。
 * 有人识别开着但只想用语音面板，就把这个关掉，输入栏回到纯文字 + 运行键。
 *
 * 存独立 prefs，不塞进 SpeechSettings：这是纯界面偏好，改它不该触发语音会话重建。
 */
internal object InputMicPreference {

    private const val PREFS = "eta_input_bar"
    private const val KEY_VISIBLE = "show_mic"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isVisible(context: Context): Boolean = prefs(context).getBoolean(KEY_VISIBLE, true)

    fun setVisible(context: Context, visible: Boolean) {
        prefs(context).edit().putBoolean(KEY_VISIBLE, visible).apply()
    }
}

/** 输入栏读取：麦克风是否要显示（不含「语音能力是否启用」的判断，调用方自己再与一下）。 */
@Composable
internal fun rememberInputMicVisible(): Boolean {
    val context = LocalContext.current
    var visible by remember { mutableStateOf(InputMicPreference.isVisible(context)) }
    DisposableEffect(context) {
        val prefs = context.applicationContext.getSharedPreferences("eta_input_bar", Context.MODE_PRIVATE)
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changed, key ->
            if (key == "show_mic") visible = changed.getBoolean("show_mic", true)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return visible
}

/** 设置页用：状态 + 写回。 */
@Composable
internal fun rememberInputMicToggle(): Pair<Boolean, (Boolean) -> Unit> {
    val context = LocalContext.current
    val visible = rememberInputMicVisible()
    return visible to { value: Boolean -> InputMicPreference.setVisible(context, value) }
}
