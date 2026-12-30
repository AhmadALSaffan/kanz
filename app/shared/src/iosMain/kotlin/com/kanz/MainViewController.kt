package com.kanz

import androidx.compose.ui.window.ComposeUIViewController
import com.kanz.di.startKanz

/** Called once from Swift when the app starts. */
fun startApp() = startKanz()
fun MainViewController() = ComposeUIViewController { App() }
