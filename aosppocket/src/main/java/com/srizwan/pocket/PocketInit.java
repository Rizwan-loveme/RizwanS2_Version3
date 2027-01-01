package com.srizwan.pocket;

import android.app.Activity;
import android.app.Application;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;

/** Set-up of the ":pocket" process. */
public final class PocketInit {
    private PocketInit() {}

    public static boolean isPocketProcess(String packageName, String processName) {
        return (packageName + ":pocket").equals(processName);
    }

    /** Upstream targets API 28. With a newer target, its screens would draw under the system bars: pad them. */
    public static void init(Application app) {
        if (Build.VERSION.SDK_INT < 35) return;
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(Activity activity) {
                if (activity.getClass().getName().endsWith(".GuestActivity")) return; // full-screen guest display
                View content = activity.findViewById(android.R.id.content);
                content.setOnApplyWindowInsetsListener((view, insets) -> {
                    Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                    return insets;
                });
                content.requestApplyInsets();
            }
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityResumed(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }
}
