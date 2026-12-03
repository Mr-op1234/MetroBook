package local.metrobook;

import android.Manifest;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

import local.metrobook.core.ServiceList;

/**
 * Switches MetroBook's own accessibility service on and off. This works only after the user has
 * granted WRITE_SECURE_SETTINGS from a computer; without it nothing here changes anything.
 */
final class AutoToggle {
    private AutoToggle() {
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    static void on(Context context) {
        if (!allowed(context) || MetroService.instance != null) {
            return;
        }
        // It may be listed but not running, for example after an update. Removing it first
        // makes Android start it again.
        write(context, ServiceList.without(read(context), name(context)));
        write(context, ServiceList.with(read(context), name(context)));
        Settings.Secure.putInt(context.getContentResolver(),
                Settings.Secure.ACCESSIBILITY_ENABLED, 1);
    }

    static void off(Context context) {
        if (!allowed(context)) {
            return;
        }
        String others = ServiceList.without(read(context), name(context));
        write(context, others);
        if (others.isEmpty()) {
            Settings.Secure.putInt(context.getContentResolver(),
                    Settings.Secure.ACCESSIBILITY_ENABLED, 0);
        }
    }

    private static String name(Context context) {
        return new ComponentName(context, MetroService.class).flattenToString();
    }

    private static String read(Context context) {
        ContentResolver resolver = context.getContentResolver();
        return Settings.Secure.getString(resolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
    }

    private static void write(Context context, String list) {
        Settings.Secure.putString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list);
    }
}
