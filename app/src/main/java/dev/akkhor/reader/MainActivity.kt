package dev.akkhor.reader

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

/** The one activity: the O01 splash, then the shell. */
class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // The system splash goes at once; the shell draws the same mark on
        // its first frame and plays the O01 exit (circle to rounded
        // square, then a fade). Only on a cold start, not on recreation.
        val coldStart = savedInstanceState == null
        splash.setOnExitAnimationListener { it.remove() }
        val app = application as AkkhorApplication
        // O01 holds until Room is open and the settings are read.
        splash.setKeepOnScreenCondition { !app.startup.isCompleted }
        setContent {
            AkkhorShell(
                app = app,
                showSplashMark = coldStart,
                onLanguage = { AppLanguage.set(this, it) },
            )
        }
    }
}
