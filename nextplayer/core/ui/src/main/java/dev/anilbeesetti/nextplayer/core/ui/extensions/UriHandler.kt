package dev.anilbeesetti.nextplayer.core.ui.extensions

import android.content.Context
import android.widget.Toast
import androidx.compose.ui.platform.UriHandler
import dev.anilbeesetti.nextplayer.core.ui.R

fun UriHandler.openUriOrShowToast(uri: String, context: Context) {
    try {
        openUri(uri = uri)
    } catch (_: Exception) {
        Toast.makeText(
            context,
            context.getString(R.string.error_opening_link),
            Toast.LENGTH_SHORT,
        ).show()
    }
}
