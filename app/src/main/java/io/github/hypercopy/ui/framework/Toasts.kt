package io.github.hypercopy.ui.framework

import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes

/**
 * 全 App 唯一的短提示入口。
 *
 * 之前 29 处 `Toast.makeText(...).show()` 散在 8 个文件里，时长和写法各不相同；
 * 统一收在这里，以后要换成长提示或换成 Snackbar 只改这一处。
 */
fun Context.toast(@StringRes resId: Int) {
    Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
}

fun Context.toast(text: CharSequence) {
    Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}

/** 需要用户读完的长提示（例如怎么去授权）。 */
fun Context.toastLong(@StringRes resId: Int) {
    Toast.makeText(this, resId, Toast.LENGTH_LONG).show()
}

fun Context.toastLong(text: CharSequence) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}