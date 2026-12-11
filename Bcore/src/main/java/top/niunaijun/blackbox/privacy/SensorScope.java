package top.niunaijun.blackbox.privacy;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.util.Log;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/**
 * Sensor permission for virtual apps.
 *
 * <p>SensorManager instances are created by the framework and cached per Context. Instead of
 * hooking native sensor calls (which differs on every OEM ROM), the sensor lists of the cached
 * instances are replaced with empty lists before the virtual application sees them. The app keeps
 * a working SensorManager object, but {@code getSensorList()}/{@code getDefaultSensor()} return
 * nothing, so it cannot open a sensor or build a hardware fingerprint from it.</p>
 */
public final class SensorScope {

    private static final String TAG = "SensorScope";
    private static boolean sLoggedUnsupported;

    private SensorScope() {
    }

    public static void applyToContext(Context context) {
        if (context == null) return;
        try {
            // Make sure the service cache is populated before patching it.
            context.getSystemService(Context.SENSOR_SERVICE);
        } catch (Throwable ignored) {
        }
        patchImpl(context);
        try {
            Context base = context;
            while (base instanceof android.content.ContextWrapper) {
                base = ((android.content.ContextWrapper) base).getBaseContext();
                patchImpl(base);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void patchImpl(Object contextImpl) {
        if (contextImpl == null) return;
        String name = contextImpl.getClass().getName();
        if (!name.equals("android.app.ContextImpl")) {
            return;
        }
        try {
            Field cacheField = findField(contextImpl.getClass(), "mServiceCache");
            if (cacheField == null) {
                logUnsupported("mServiceCache not found on " + name);
                return;
            }
            cacheField.setAccessible(true);
            Object value = cacheField.get(contextImpl);
            if (!(value instanceof Object[])) {
                return;
            }
            Object[] cache = (Object[]) value;
            for (Object service : cache) {
                if (service instanceof SensorManager) {
                    emptySensorLists((SensorManager) service);
                }
            }
        } catch (Throwable t) {
            logUnsupported("Unable to patch sensor cache: " + t.getMessage());
        }
    }

    public static void emptySensorLists(SensorManager manager) {
        if (manager == null) return;
        List<Sensor> empty = new ArrayList<>();
        setListField(manager, "mSensorList", empty);
        setListField(manager, "mFullSensorList", empty);
        setListField(manager, "mDynamicSensorList", empty);
    }

    private static <T> void setListField(Object target, String name, List<T> value) {
        try {
            Field field = findField(target.getClass(), name);
            if (field == null) return;
            field.setAccessible(true);
            Class<?> type = field.getType();
            if (!List.class.isAssignableFrom(type)) return;
            try {
                field.set(target, value);
            } catch (IllegalAccessException e) {
                try {
                    java.lang.reflect.Field modifiers = java.lang.reflect.Field.class
                            .getDeclaredField("modifiers");
                    modifiers.setAccessible(true);
                    modifiers.setInt(field, field.getModifiers()
                            & ~java.lang.reflect.Modifier.FINAL);
                    field.set(target, value);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static Field findField(Class<?> clazz, String name) {
        Class<?> current = clazz;
        while (current != null) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException e) {
                current = current.getSuperclass();
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static void logUnsupported(String message) {
        if (sLoggedUnsupported) return;
        sLoggedUnsupported = true;
        Log.w(TAG, message);
    }
}
