package com.kharcha.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.kharcha.app.ui.AppNav
import com.kharcha.app.ui.theme.KharchaTheme
import com.kharcha.app.ui.theme.ThemeSettings

class MainActivity : ComponentActivity() {

    /** Set when the app is opened from a "needs a tag" notification. */
    private val openReview = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeSettings.load(this)
        enableEdgeToEdge()
        openReview.value = intent?.getBooleanExtra(EXTRA_REVIEW, false) == true
        setContent {
            KharchaTheme {
                AppNav(openReview = openReview.value, onReviewOpened = { openReview.value = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_REVIEW, false)) openReview.value = true
    }

    companion object {
        const val EXTRA_REVIEW = "open_review"
    }
}
