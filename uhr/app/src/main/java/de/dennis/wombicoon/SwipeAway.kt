package de.dennis.wombicoon

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material.SwipeToDismissBox

// Nach rechts wischen schließt die Ansicht wie die Zurück-Taste
@Composable
fun SwipeAway(content: @Composable () -> Unit) {
    val act = LocalContext.current as? Activity
    SwipeToDismissBox(onDismissed = {
        act?.finish()
        if (Build.VERSION.SDK_INT >= 34) act?.overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }) { isBackground ->
        if (isBackground) Box(Modifier.fillMaxSize().background(Color.Black)) else content()
    }
}
