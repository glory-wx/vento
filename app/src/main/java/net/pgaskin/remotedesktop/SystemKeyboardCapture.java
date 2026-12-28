package net.pgaskin.remotedesktop;

import android.content.Context;
import android.view.Window;
import android.view.WindowManager;
import java.lang.reflect.Method;

/** Public API 36.1 bridge, keeping the v10 compileSdk/toolchain unchanged. */
final class SystemKeyboardCapture {
    private static final Method SET_CAPTURE = findMethod();

    private static Method findMethod() {
        try {
            return WindowManager.LayoutParams.class.getMethod("setKeyboardCaptureEnabled", boolean.class);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    static boolean supported() { return SET_CAPTURE != null; }

    static boolean enabled(Context context) {
        return context.getSharedPreferences("keyboard_capture", Context.MODE_PRIVATE)
                .getBoolean("enabled", false);
    }

    static void apply(Context context, Window window, boolean active) {
        if (SET_CAPTURE == null || window == null) return;
        final WindowManager.LayoutParams attrs = window.getAttributes();
        try {
            SET_CAPTURE.invoke(attrs, active && enabled(context));
            window.setAttributes(attrs);
        } catch (ReflectiveOperationException e) {
            android.util.Log.w("KeyboardCapture", "System keyboard capture unavailable", e);
        }
    }
}
