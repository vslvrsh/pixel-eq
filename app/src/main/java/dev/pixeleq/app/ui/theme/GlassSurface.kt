package dev.pixeleq.app.ui.theme

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import java.util.function.Consumer

private fun computeBlurAllowed(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
    val pm = context.getSystemService(PowerManager::class.java)
    if (pm?.isPowerSaveMode == true) return false
    val wm = context.getSystemService(WindowManager::class.java)
    if (wm?.isCrossWindowBlurEnabled == false) return false
    return runCatching {
        Settings.Global.getInt(context.contentResolver, "disable_window_blurs", 0) == 0
    }.getOrDefault(true)
}

@Composable
fun rememberFrostedBlurEnabled(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember(context) { mutableStateOf(computeBlurAllowed(context)) }
    DisposableEffect(context, lifecycleOwner) {
        val refresh = { enabled = computeBlurAllowed(context) }
        val wm = context.getSystemService(WindowManager::class.java)
        val blurListener = Consumer<Boolean> { refresh() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { wm?.addCrossWindowBlurEnabledListener(ContextCompat.getMainExecutor(context), blurListener) }
        }
        val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { refresh() }
        }
        ContextCompat.registerReceiver(
            context, powerReceiver,
            IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        val lifecycleObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            runCatching { context.unregisterReceiver(powerReceiver) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                runCatching { wm?.removeCrossWindowBlurEnabledListener(blurListener) }
            }
        }
    }
    return enabled
}

fun Modifier.frostedChrome(
    hazeState: HazeState,
    active: Boolean,
    tintColor: Color,
    blurRadius: Dp = 22.dp
): Modifier = composed {
    val blurAllowed = rememberFrostedBlurEnabled()
    val fallbackIdle = MaterialTheme.colorScheme.surface
    when {
        !active -> this.background(fallbackIdle)
        blurAllowed -> this.hazeEffect(
            state = hazeState,
            style = HazeStyle(
                backgroundColor = tintColor,
                tint = HazeTint(tintColor.copy(alpha = 0.72f)),
                blurRadius = blurRadius,
                noiseFactor = 0.03f
            )
        )
        else -> this.background(tintColor)
    }
}

@Composable
fun ApplyDialogWindowBlur(blurRadiusPx: Int = 44) {
    val blurAllowed = rememberFrostedBlurEnabled()
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        if (blurAllowed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            runCatching {
                window.setBackgroundBlurRadius(blurRadiusPx)
                window.attributes = window.attributes.apply { blurBehindRadius = blurRadiusPx }
            }
        }
    }
}
