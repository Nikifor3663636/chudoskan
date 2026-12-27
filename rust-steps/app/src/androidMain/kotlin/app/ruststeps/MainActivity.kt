package app.ruststeps

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import app.ruststeps.core.Settings
import app.ruststeps.ui.Root
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val rust get() = application as RustSteps

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val loaded by rust.app.collectAsState()
            val app = loaded ?: return@setContent
            val settings by app.settings.state.collectAsState()
            val dark = when (settings.theme) {
                Settings.Theme.AUTO -> isSystemInDarkTheme()
                Settings.Theme.LIGHT -> false
                Settings.Theme.DARK -> true
            }
            // Часы и значки в строке состояния должны быть видны и при своей теме приложения.
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            Root(app)
        }
        if (savedInstanceState == null) pair(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pair(intent)
    }

    /** Ссылка `ruststeps://pair?…` из QR-кода. */
    private fun pair(intent: Intent?) {
        val uri = intent?.dataString?.takeIf { intent.action == Intent.ACTION_VIEW } ?: return
        withApp { app, phone -> phone.pair(app, uri) }
    }

    override fun onStart() {
        super.onStart()
        withApp { _, phone ->
            phone.screen = WeakReference(this)
            phone.sync.start()
        }
    }

    override fun onResume() {
        super.onResume()
        withApp { app, _ -> app.tracker.visible = true }
    }

    override fun onPause() {
        rust.app.value?.tracker?.visible = false
        super.onPause()
    }

    override fun onStop() {
        rust.app.value?.let {
            (it.device as AndroidPhone).sync.stop()
            // Систему ничто не удержит от выгрузки процесса: записываем прогресс сразу.
            it.save()
        }
        super.onStop()
    }

    private fun withApp(run: (App, AndroidPhone) -> Unit) {
        lifecycleScope.launch {
            val app = rust.app.filterNotNull().first()
            run(app, app.device as AndroidPhone)
        }
    }
}
