package com.coda.music

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.coda.music.playback.SteeringWheelKeys
import com.coda.music.ui.CodaRoot

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as CodaApp).container }

    @androidx.compose.material3.ExperimentalMaterial3Api
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = container
        setContent {
            Surface(modifier = Modifier.fillMaxSize()) {
                CodaRoot(container)
            }
        }
    }

    /** 前台时直接消费方向盘/蓝牙媒体键，避免漏给系统或触发双跳。 */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (container.library.settings.value.steeringWheelEnabled &&
            SteeringWheelKeys.isMediaKey(event.keyCode)
        ) {
            SteeringWheelKeys.handle(container.player, event.keyCode, event.action, event.repeatCount)
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}