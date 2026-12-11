package top.niunaijun.blackbox.privacy;

import android.database.Cursor;
import android.database.MatrixCursor;

import java.util.HashMap;
import java.util.Map;

/**
 * Rewrites identity values returned by the settings provider (android_id, OAID/AAID, Bluetooth
 * address). This catches both {@code Settings.Secure.getString()} and direct provider queries.
 */
public final class SettingsSpoof {

    private SettingsSpoof() {
    }

    public static Cursor rewrite(Cursor cursor, PrivacyConfig config) {
        if (cursor == null || config == null || !config.fingerprintSpoof) return cursor;
        int nameIndex = indexOf(cursor, "name");
        int valueIndex = indexOf(cursor, "value");
        if (nameIndex < 0 || valueIndex < 0) return cursor;

        Map<String, String> values = new HashMap<>();
        put(values, "android_id", config.androidId);
        put(values, "oaid", config.oaid);
        put(values, "aaid", config.aaid);
        put(values, "advertising_id", config.aaid);
        put(values, "advertising_id_huawei", config.oaid);
        put(values, "bluetooth_address", config.btMac);
        put(values, "bluetooth_name", config.buildModel);

        String[] columns = cursor.getColumnNames();
        MatrixCursor result = new MatrixCursor(columns);
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            MatrixCursor.RowBuilder builder = result.newRow();
            String name = cursor.getString(nameIndex);
            for (int i = 0; i < columns.length; i++) {
                if (i == valueIndex && name != null && values.containsKey(name)) {
                    builder.add(values.get(name));
                } else {
                    builder.add(valueAt(cursor, i));
                }
            }
        }
        cursor.close();
        return result;
    }

    private static void put(Map<String, String> map, String key, String value) {
        if (value != null && !value.isEmpty()) map.put(key, value);
    }

    private static int indexOf(Cursor cursor, String name) {
        String[] columns = cursor.getColumnNames();
        if (columns == null) return -1;
        for (int i = 0; i < columns.length; i++) {
            if (name.equalsIgnoreCase(columns[i])) return i;
        }
        return -1;
    }

    private static Object valueAt(Cursor cursor, int index) {
        switch (cursor.getType(index)) {
            case Cursor.FIELD_TYPE_NULL:
                return null;
            case Cursor.FIELD_TYPE_INTEGER:
                return cursor.getLong(index);
            case Cursor.FIELD_TYPE_FLOAT:
                return cursor.getDouble(index);
            case Cursor.FIELD_TYPE_BLOB:
                return cursor.getBlob(index);
            default:
                return cursor.getString(index);
        }
    }
}
