package com.kmab.deft

import android.app.Activity
import android.os.Bundle

/**
 * Receives "Open with" requests for book files from other apps, and deft:// links, which only open Deft for now. It
 * shows nothing: it hands the file to the library in Deft's own task and finishes, so the sending app's task never
 * holds Deft's screens.
 */
class OpenWithActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) startActivity(OpenedFileIntent.forward(this, intent))
        finish()
    }
}
