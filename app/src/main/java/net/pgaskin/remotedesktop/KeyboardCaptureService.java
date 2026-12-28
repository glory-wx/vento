package net.pgaskin.remotedesktop;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.accessibility.AccessibilityEvent;
import java.lang.ref.WeakReference;
import java.util.HashSet;
import java.util.Set;

/** Optional early keyboard filter. No screen content is requested or read. */
public final class KeyboardCaptureService extends AccessibilityService {
    private static WeakReference<SessionActivity> target = new WeakReference<>(null);
    private final Set<Long> held = new HashSet<>();

    static void activate(SessionActivity activity) {
        target = new WeakReference<>(activity);
    }

    static void deactivate(SessionActivity activity) {
        if (target.get() == activity) target.clear();
    }

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        final long key = ((long) event.getDeviceId() << 32) | (event.getKeyCode() & 0xffffffffL);
        final boolean wasHeld = held.contains(key);
        if (event.getAction() == KeyEvent.ACTION_UP) held.remove(key);
        final InputDevice device = event.getDevice();
        if (device == null || !device.isExternal()
                || !event.isFromSource(InputDevice.SOURCE_KEYBOARD)) return false;
        // Keep phone navigation and volume/power controls available as an exit.
        switch (event.getKeyCode()) {
            case KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_APP_SWITCH,
                    KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP,
                    KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE:
                return false;
        }
        final SessionActivity activity = target.get();
        final boolean handled = activity != null && activity.captureHardwareKey(event);
        if (handled && event.getAction() == KeyEvent.ACTION_DOWN) held.add(key);
        // An accepted down must never leak its up to a newly focused local app.
        return handled || wasHeld;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    private void releaseKeys() {
        final SessionActivity activity = target.get();
        if (!held.isEmpty() && activity != null) activity.releaseCapturedKeys();
        held.clear();
    }

    @Override public void onInterrupt() { releaseKeys(); }

    @Override public void onDestroy() {
        releaseKeys();
        super.onDestroy();
    }
}
