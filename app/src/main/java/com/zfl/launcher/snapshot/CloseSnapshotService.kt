package com.zfl.launcher.snapshot

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Purpose: optional accessibility service "ZFL app close snapshot" (Settings → Accessibility →
 * Downloaded apps). Its only job is to take screenshots of the app opened from a ZFL icon, so the
 * close animation can shrink a picture of the app's last screen into the icon
 * (Animation tuning → Close → "Close: app's last screen").
 * Invocation: bound by the system once the user turns it on; [CloseSnapshots] drives the captures.
 * Contract: declares canTakeScreenshot and only window-state events (which app's window is in front),
 * cannot read window content and performs no actions. Pictures stay in memory and are dropped as
 * soon as the close animation ends; nothing is saved or sent. Separate from the Island service so
 * Island keeps its "cannot read the screen" promise.
 * Verification: on-device only (the screenshot API needs a real display).
 */
class CloseSnapshotService : AccessibilityService() {
    override fun onServiceConnected(): Unit {
        super.onServiceConnected()
        CloseSnapshots.attach(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?): Unit {
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CloseSnapshots.windowChanged(event.packageName)
        }
    }

    override fun onInterrupt(): Unit = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        CloseSnapshots.detach(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy(): Unit {
        CloseSnapshots.detach(this)
        super.onDestroy()
    }
}
