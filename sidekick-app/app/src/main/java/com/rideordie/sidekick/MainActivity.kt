package com.rideordie.sidekick

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.rideordie.sidekick.ui.Onboarding
import com.rideordie.sidekick.ui.Palette
import com.rideordie.sidekick.ui.Permits
import com.rideordie.sidekick.ui.RideTheme
import com.rideordie.sidekick.ui.SettingsScreen
import com.rideordie.sidekick.ui.TalkActions
import com.rideordie.sidekick.ui.TalkScreen
import com.rideordie.sidekick.ui.TrackerScreen

class MainActivity : ComponentActivity() {
    private val vm: SidekickViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // (it sits on a stand next to the TV: the screen stays on while the app is open)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        testHooks(intent)
        setContent {
            RideTheme { App(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        testHooks(intent)
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        vm.onBackground()
        super.onStop()
    }

    /** Debug (test) builds only: the automatic checks point the app at a stand-in server. */
    private fun testHooks(i: Intent?) {
        if (!BuildConfig.DEBUG || i == null) return
        val base = i.getStringExtra("test_base") ?: return
        vm.useTestServer(base, i.getStringExtra("test_wiki") ?: base, i.getStringExtra("test_key") ?: "")
    }
}

@Composable
private fun App(vm: SidekickViewModel) {
    val ctx = LocalContext.current
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    var mic by remember { mutableStateOf(granted(Manifest.permission.RECORD_AUDIO)) }
    var cam by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
    var afterMic by remember { mutableStateOf<(() -> Unit)?>(null) }
    var afterCam by remember { mutableStateOf<(() -> Unit)?>(null) }
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        mic = ok
        val then = afterMic
        afterMic = null
        if (ok) then?.invoke()
        else vm.notice = "The microphone isn't allowed, so I can't hear you. You can type, or allow it in the phone's settings."
    }
    val camAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        cam = ok
        val then = afterCam
        afterCam = null
        if (ok) then?.invoke()
        else vm.notice = "The camera isn't allowed, so I can't see the TV. You can allow it in the phone's settings."
    }
    fun withMic(then: () -> Unit) {
        if (mic || granted(Manifest.permission.RECORD_AUDIO)) {
            mic = true
            then()
        } else {
            afterMic = then
            micAsk.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    fun withCam(then: () -> Unit) {
        if (cam || granted(Manifest.permission.CAMERA)) {
            cam = true
            then()
        } else {
            afterCam = then
            camAsk.launch(Manifest.permission.CAMERA)
        }
    }

    var screen by rememberSaveable { mutableStateOf("talk") }
    BackHandler(enabled = vm.onboarded && screen != "talk") { screen = "talk" }

    Box(Modifier.fillMaxSize().background(Palette.Night).safeDrawingPadding()) {
        when {
            !vm.onboarded -> Onboarding(
                vm,
                Permits(mic, cam, { micAsk.launch(Manifest.permission.RECORD_AUDIO) }, { camAsk.launch(Manifest.permission.CAMERA) }),
            )
            screen == "tracker" -> TrackerScreen(vm) { screen = "talk" }
            screen == "settings" -> SettingsScreen(vm) { screen = "talk" }
            else -> TalkScreen(
                vm,
                TalkActions(
                    talk = { withMic { vm.talk() } },
                    handsFree = { on -> if (on) withMic { vm.switchHandsFree(true) } else vm.switchHandsFree(false) },
                    camera = { on -> if (on) withCam { vm.setCamera(true) } else vm.setCamera(false) },
                    watch = { on -> if (on) withCam { vm.switchWatching(true) } else vm.switchWatching(false) },
                    look = { withCam { vm.lookNow() } },
                    openTracker = { screen = "tracker" },
                    openSettings = { screen = "settings" },
                ),
            )
        }
    }
}
