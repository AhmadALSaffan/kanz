package com.kanz

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import com.kanz.platform.CurrentActivity
import com.kanz.platform.NotificationPermission

/** A FragmentActivity because the system's fingerprint dialog needs one. */
class MainActivity : FragmentActivity() {
    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission(), NotificationPermission::answered)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        CurrentActivity.set(this)
        NotificationPermission.attach(notifications)
        // No picture of the balance in the list of recent apps.
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        setContent { App() }
    }
}
