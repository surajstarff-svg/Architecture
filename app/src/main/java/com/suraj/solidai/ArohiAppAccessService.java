package com.suraj.solidai;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;
import android.content.SharedPreferences;
import java.util.HashSet;
import java.util.Set;

/**
 * Explicitly opt-in, visible accessibility bridge.
 * This first integration only observes package/event metadata for user-selected apps.
 * It does not read screen text, click controls, send messages, follow, subscribe, post,
 * purchase, delete, or execute queued actions.
 */
public class ArohiAppAccessService extends AccessibilityService {
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        String packageName = event.getPackageName().toString();
        SharedPreferences prefs = getSharedPreferences("solid_memory", MODE_PRIVATE);
        Set<String> selected = prefs.getStringSet("app_control_selected_packages", new HashSet<>());
        if (selected == null || !selected.contains(packageName)) return;

        // Store only a minimal timestamped package event; never capture text or view content.
        prefs.edit()
                .putString("app_access_last_package", packageName)
                .putLong("app_access_last_event_at", System.currentTimeMillis())
                .apply();
    }

    @Override
    public void onInterrupt() {
        // No ongoing automation is running in this observation-only integration.
    }
}
