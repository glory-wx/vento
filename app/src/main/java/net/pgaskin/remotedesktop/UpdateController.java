// SPDX-License-Identifier: GPL-3.0-or-later
package net.pgaskin.remotedesktop;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.core.content.FileProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;

final class UpdateController {
    // All state transitions run on the main thread.
    private static boolean downloading;
    private static java.util.function.Consumer<AppUpdate> pendingCheck;

    static void check(ComponentActivity activity, boolean manual) {
        SharedPreferences prefs = activity.getSharedPreferences("updates", 0);
        long age = System.currentTimeMillis() - prefs.getLong("lastCheck", 0);
        if (!manual && age >= 0 && age < 86400000L) return;
        if (downloading) {
            if (manual) toast(activity, R.string.update_busy);
            return;
        }
        if (manual) toast(activity, R.string.update_checking);

        // Opening Settings during the startup check transfers its result to that screen.
        boolean checking = pendingCheck != null;
        if (checking && !manual) return;
        pendingCheck = update -> {
            if (!visible(activity)) return;
            if (update == null) {
                if (manual) toast(activity, R.string.update_failed);
                return;
            }
            prefs.edit().putLong("lastCheck", System.currentTimeMillis()).apply();
            if (update.code <= BuildConfig.VERSION_CODE) {
                if (manual) toast(activity, R.string.update_current);
                return;
            }
            new AlertDialog.Builder(activity)
                    .setMessage(activity.getString(R.string.update_offer, update.tag))
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.update_install,
                            (dialog, button) -> download(activity, update))
                    .show();
        };
        if (checking) return;
        new Thread(() -> {
            try {
                AppUpdate update = AppUpdate.latest();
                activity.runOnUiThread(() -> finishCheck(update));
            } catch (Exception e) {
                activity.runOnUiThread(() -> finishCheck(null));
            }
        }, "update-check").start();
    }

    private static void finishCheck(AppUpdate update) {
        java.util.function.Consumer<AppUpdate> callback = pendingCheck;
        pendingCheck = null;
        callback.accept(update);
    }

    private static boolean visible(ComponentActivity activity) {
        return !activity.isFinishing() && activity.getLifecycle().getCurrentState()
                .isAtLeast(Lifecycle.State.RESUMED);
    }

    private static void download(ComponentActivity activity, AppUpdate update) {
        if (downloading) return;
        downloading = true;
        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle(R.string.update_install)
                .setMessage(update.tag)
                .setNegativeButton(android.R.string.cancel, (dialog, button) -> dialog.cancel())
                .show();
        Thread worker = new Thread(() -> {
            Intent install = null;
            try {
                java.io.File file = update.download(activity, text ->
                        activity.runOnUiThread(() -> progress.setMessage(text)));
                Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".files", file);
                install = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
                // All sources failed or the user cancelled.
            }
            Intent result = install;
            activity.runOnUiThread(() -> {
                downloading = false;
                if (!progress.isShowing()) return;
                progress.dismiss();
                if (!visible(activity)) return;
                if (result == null) toast(activity, R.string.update_failed);
                else install(activity, result);
            });
        }, "update-download");
        progress.setOnCancelListener(dialog -> worker.interrupt());
        LifecycleEventObserver observer = (owner, event) -> {
            if (event == Lifecycle.Event.ON_DESTROY) progress.cancel();
        };
        activity.getLifecycle().addObserver(observer);
        progress.setOnDismissListener(dialog -> activity.getLifecycle().removeObserver(observer));
        worker.start();
    }

    private static void install(ComponentActivity activity, Intent apk) {
        try {
            if (activity.getPackageManager().canRequestPackageInstalls()) {
                activity.startActivity(apk);
                return;
            }
            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName())));
            activity.getLifecycle().addObserver(new LifecycleEventObserver() {
                private boolean paused;

                @Override public void onStateChanged(androidx.lifecycle.LifecycleOwner owner, Lifecycle.Event event) {
                    if (event == Lifecycle.Event.ON_PAUSE) paused = true;
                    if (paused && event == Lifecycle.Event.ON_RESUME) {
                        owner.getLifecycle().removeObserver(this);
                        if (activity.getPackageManager().canRequestPackageInstalls()) install(activity, apk);
                        else toast(activity, R.string.update_permission);
                    }
                }
            });
        } catch (RuntimeException e) {
            toast(activity, R.string.update_permission);
        }
    }

    private static void toast(ComponentActivity activity, int message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
