package com.hfq.poolball

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.hfq.poolball.i18n.AppLocale
import com.hfq.poolball.ui.AppScreen
import com.hfq.poolball.ui.GameScreen
import com.hfq.poolball.ui.HomeScreen
import com.hfq.poolball.ui.PoolColors
import com.hfq.poolball.ui.PoolTheme

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    private val vm: PoolViewModel by viewModels()
    private var debugReceiver: BroadcastReceiver? = null

    private val isDebug: Boolean by lazy {
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (isDebug) registerDebugReceiver()

        setContent {
            PoolTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = PoolColors.BgDeep) {
                    val ui by vm.ui
                    when (ui.screen) {
                        AppScreen.HOME -> HomeScreen(
                            ui = ui.home,
                            onStart = vm::startMatch,
                            onUpdateSettings = vm::updateSettings,
                            onPlayClick = vm::playClick,
                        )
                        AppScreen.GAME -> GameScreen(ui = ui, vm = vm)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        vm.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        debugReceiver?.let {
            runCatching { unregisterReceiver(it) }
        }
        debugReceiver = null
        super.onDestroy()
    }

    /**
     * 调试自动化钩子（仅 debug 包）：通过 adb broadcast 免触控驱动开局/出杆/放球，
     * 便于在无法注入触摸的设备上做回归与截图。发布包不会注册。
     */
    private fun registerDebugReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    ACTION_DEBUG_START -> vm.debugStart(
                        practice = intent.getBooleanExtra("practice", false),
                        difficultyName = intent.getStringExtra("difficulty") ?: "NORMAL",
                    )
                    ACTION_DEBUG_SHOOT -> vm.debugShoot(
                        angleDeg = if (intent.hasExtra("angle")) intent.getDoubleExtra("angle", 0.0) else null,
                        power = if (intent.hasExtra("power")) intent.getFloatExtra("power", 0.65f) else null,
                        side = if (intent.hasExtra("side")) intent.getFloatExtra("side", 0f) else null,
                        top = if (intent.hasExtra("top")) intent.getFloatExtra("top", 0f) else null,
                    )
                    ACTION_DEBUG_PLACE -> vm.debugPlace(
                        x = intent.getFloatExtra("x", -0.75f),
                        z = intent.getFloatExtra("z", 0f),
                    )
                    ACTION_DEBUG_LEAVE -> vm.leaveToHome()
                }
            }
        }
        debugReceiver = receiver
        val filter = IntentFilter().apply {
            addAction(ACTION_DEBUG_START)
            addAction(ACTION_DEBUG_SHOOT)
            addAction(ACTION_DEBUG_PLACE)
            addAction(ACTION_DEBUG_LEAVE)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(receiver, filter)
        }
    }

    private companion object {
        const val ACTION_DEBUG_START = "com.hfq.poolball.DEBUG_START"
        const val ACTION_DEBUG_SHOOT = "com.hfq.poolball.DEBUG_SHOOT"
        const val ACTION_DEBUG_PLACE = "com.hfq.poolball.DEBUG_PLACE"
        const val ACTION_DEBUG_LEAVE = "com.hfq.poolball.DEBUG_LEAVE"
    }
}
