package com.mughni.jagatv;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Real-time app switch detection and remote-key activity observer for idle sleep. */
public class GuardAccessibilityService extends AccessibilityService {
    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        GuardRuntime.accessibility = this;
        GuardRuntime.updateInteraction();
        GuardService.start(this);
        GuardRuntime.requestEvaluate();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        int type = event.getEventType();
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                && type != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return;

        // Any window change means the user (or an app launch) did something.
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            GuardRuntime.updateInteraction();
        }
        CharSequence pkgSeq = event.getPackageName();
        if (pkgSeq == null) return;
        String pkg = pkgSeq.toString();
        if (AppCatalog.isNonAppWindow(this, pkg)) return;
        // Own-package window events can be emitted by our blocker overlay itself.
        // Only the real MainActivity should be treated as a foreground app switch.
        if (getPackageName().equals(pkg)) {
            CharSequence cls = event.getClassName();
            if (cls == null || !MainActivity.class.getName().contentEquals(cls)) return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            GuardRuntime.onForeground(pkg);
        }
    }

    @Override
    public boolean onKeyEvent(KeyEvent event) {
        GuardRuntime.updateInteraction();
        return false; // never consume remote keys, just observe activity
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (GuardRuntime.accessibility == this) GuardRuntime.accessibility = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        if (GuardRuntime.accessibility == this) GuardRuntime.accessibility = null;
        super.onDestroy();
    }
}
