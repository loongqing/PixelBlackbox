package top.niunaijun.blackbox.privacy;

import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import top.niunaijun.blackbox.core.env.BEnvironment;

/**
 * Filters ContentProvider results for the contact / storage / blank-data scopes.
 *
 * <p>The filter works on the {@code IContentProvider} proxy used by every virtual app, so it covers
 * {@code ContentResolver.query()}, {@code CursorLoader}, Room/SQLite based clients and provider
 * SDKs without patching each library.</p>
 */
public final class ProviderScopeFilter {

    private static final String TAG = "ProviderScopeFilter";

    private ProviderScopeFilter() {
    }

    public static final class Prepared {
        public Uri uri;
        public String[] originalProjection;
        public String[] rewrittenProjection;
        public boolean contactScope;
        public boolean mediaScope;
        public boolean blankData;
        public String filterColumn;
        public int projectionIndex = -1;
    }

    /** Finds the Uri argument and rewrites the projection so the filter can see the join column. */
    public static Prepared prepare(PrivacyConfig config, Object[] args) {
        Prepared prepared = new Prepared();
        if (config == null || args == null) return prepared;
        int uriIndex = -1;
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof Uri) {
                uriIndex = i;
                break;
            }
        }
        if (uriIndex < 0) return prepared;
        Uri uri = (Uri) args[uriIndex];
        if (uri == null) return prepared;
        prepared.uri = uri;

        String authority = safeAuthority(uri);
        String path = uri.getPath() == null ? "" : uri.getPath();
        int projectionIndex = findProjectionIndex(args, uriIndex);
        String[] projection = projectionIndex >= 0 ? (String[]) args[projectionIndex] : null;
        prepared.originalProjection = projection;
        prepared.projectionIndex = projectionIndex;

        prepared.blankData = isBlankDataSource(config, authority, path);
        prepared.mediaScope = config.storageScope && isMediaAuthority(authority);
        prepared.contactScope = config.contactScope && isContactsAuthority(authority);

        if (prepared.blankData) {
            return prepared;
        }

        List<String> extra = new ArrayList<>();
        if (prepared.mediaScope) {
            extra.add("_data");
            extra.add("_id");
        } else if (prepared.contactScope) {
            String column = contactFilterColumn(path);
            prepared.filterColumn = column;
            extra.add(column);
        }

        if (!extra.isEmpty()) {
            String[] rewritten = appendColumns(projection, extra);
            if (rewritten != null) {
                if (projectionIndex >= 0) {
                    args[projectionIndex] = rewritten;
                }
                prepared.rewrittenProjection = rewritten;
            }
        }
        return prepared;
    }

    /** Applies the configured scope to the cursor returned by the real provider. */
    public static Cursor apply(PrivacyConfig config, Prepared prepared, Cursor cursor) {
        if (prepared == null || prepared.uri == null) return cursor;
        if (config == null) return cursor;
        try {
            if (prepared.blankData) {
                return emptyCursor(prepared.originalProjection, cursor);
            }
            if (prepared.contactScope) {
                if (config.contactIds.isEmpty()) {
                    return emptyCursor(prepared.originalProjection, cursor);
                }
                return filterContacts(config, prepared, cursor);
            }
            if (prepared.mediaScope) {
                return filterMedia(config, prepared, cursor);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Scope filter failed: " + t.getMessage());
        }
        return cursor;
    }

    private static Cursor filterContacts(PrivacyConfig config, Prepared prepared, Cursor cursor) {
        if (cursor == null) return null;
        String column = prepared.filterColumn;
        int columnIndex = indexOf(cursor, column);
        if (columnIndex < 0) {
            // Some providers expose contact ids under a different name.
            columnIndex = indexOf(cursor, "_id");
        }
        if (columnIndex < 0) {
            cursor.close();
            return emptyCursor(prepared.originalProjection, null);
        }
        Set<Long> allowed = new HashSet<>(config.contactIds);
        MatrixCursor result = new MatrixCursor(outputColumns(prepared, cursor));
        int[] sourceToTarget = mapping(prepared, cursor);
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            long id = longAt(cursor, columnIndex);
            if (!allowed.contains(id)) continue;
            addRow(result, cursor, sourceToTarget);
        }
        cursor.close();
        return result;
    }

    private static Cursor filterMedia(PrivacyConfig config, Prepared prepared, Cursor cursor) {
        if (cursor == null) return null;
        int dataIndex = indexOf(cursor, "_data");
        if (dataIndex < 0) {
            cursor.close();
            return emptyCursor(prepared.originalProjection, null);
        }
        File scope = BEnvironment.getStorageScopeDir(PrivacyRuntime.packageName(),
                PrivacyRuntime.userId());
        MatrixCursor result = new MatrixCursor(outputColumns(prepared, cursor));
        int[] sourceToTarget = mapping(prepared, cursor);
        int relativeIndex = indexOf(cursor, "relative_path");
        int nameIndex = indexOf(cursor, "display_name");
        int idIndex = indexOf(cursor, "_id");
        cursor.moveToPosition(-1);
        while (cursor.moveToNext()) {
            String data = cursor.getString(dataIndex);
            if (TextUtils.isEmpty(data) && relativeIndex >= 0 && nameIndex >= 0) {
                String relative = cursor.getString(relativeIndex);
                String name = cursor.getString(nameIndex);
                if (!TextUtils.isEmpty(relative) && !TextUtils.isEmpty(name)) {
                    data = "/storage/emulated/0/" + relative + "/" + name;
                }
            }
            if (isMapped(data, scope)) {
                if (idIndex >= 0) {
                    StorageScopeState.allow(cursor.getLong(idIndex));
                }
                addRow(result, cursor, sourceToTarget);
            }
        }
        cursor.close();
        return result;
    }

    /** true if the provider row points at a file that exists inside this app's storage scope. */
    private static boolean isMapped(String data, File scope) {
        if (TextUtils.isEmpty(data) || scope == null) return false;
        String relative = data;
        String[] prefixes = {
                "/storage/emulated/0/", "/sdcard/", "/storage/self/primary/",
                "/mnt/sdcard/"
        };
        for (String prefix : prefixes) {
            if (relative.startsWith(prefix)) {
                relative = relative.substring(prefix.length());
                break;
            }
        }
        if (relative.startsWith("/")) return false;
        try {
            return new File(scope, relative).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    public static Cursor emptyResult(Prepared prepared) {
        return emptyCursor(prepared == null ? null : prepared.originalProjection, null);
    }

    private static MatrixCursor emptyCursor(String[] projection, Cursor source) {
        String[] columns = projection;
        if (columns == null) {
            columns = source == null ? new String[]{"_id"} : source.getColumnNames();
        }
        if (columns == null || columns.length == 0) columns = new String[]{"_id"};
        if (source != null) {
            try {
                source.close();
            } catch (Throwable ignored) {
            }
        }
        return new MatrixCursor(columns);
    }

    private static String[] outputColumns(Prepared prepared, Cursor cursor) {
        if (prepared.originalProjection != null) {
            return prepared.originalProjection;
        }
        List<String> columns = new ArrayList<>(Arrays.asList(cursor.getColumnNames()));
        if (prepared.rewrittenProjection != null) {
            if (prepared.mediaScope) {
                columns.remove("_data");
                columns.remove("_id");
            }
            if (prepared.contactScope && prepared.filterColumn != null) {
                columns.remove(prepared.filterColumn);
            }
        }
        return columns.toArray(new String[0]);
    }

    private static int[] mapping(Prepared prepared, Cursor cursor) {
        String[] output = outputColumns(prepared, cursor);
        int[] map = new int[output.length];
        for (int i = 0; i < output.length; i++) {
            map[i] = indexOf(cursor, output[i]);
        }
        return map;
    }

    private static void addRow(MatrixCursor result, Cursor cursor, int[] sourceToTarget) {
        MatrixCursor.RowBuilder builder = result.newRow();
        for (int target : sourceToTarget) {
            if (target < 0) {
                builder.add(null);
            } else {
                builder.add(valueAt(cursor, target));
            }
        }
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
            case Cursor.FIELD_TYPE_STRING:
            default:
                return cursor.getString(index);
        }
    }

    private static long longAt(Cursor cursor, int index) {
        try {
            return cursor.getLong(index);
        } catch (Throwable t) {
            try {
                return Long.parseLong(cursor.getString(index));
            } catch (Throwable ignored) {
                return Long.MIN_VALUE;
            }
        }
    }

    private static int indexOf(Cursor cursor, String column) {
        if (cursor == null || column == null) return -1;
        String[] names = cursor.getColumnNames();
        if (names == null) return -1;
        for (int i = 0; i < names.length; i++) {
            if (column.equalsIgnoreCase(names[i])) return i;
        }
        return -1;
    }

    private static String[] appendColumns(String[] projection, List<String> extra) {
        if (projection == null) return null;
        List<String> result = new ArrayList<>(Arrays.asList(projection));
        for (String column : extra) {
            if (column == null) continue;
            boolean found = false;
            for (String existing : result) {
                if (column.equalsIgnoreCase(existing)) {
                    found = true;
                    break;
                }
            }
            if (!found) result.add(column);
        }
        return result.toArray(new String[0]);
    }

    private static int findProjectionIndex(Object[] args, int uriIndex) {
        // IContentProvider.query(attributionSource, uri, projection, bundle, signal)
        // or the legacy query(callingPkg, uri, projection, selection, args, sortOrder, signal).
        // Never guess: the next argument is the projection in every supported signature, and the
        // only other String[] is the selection arguments, which must not be rewritten.
        if (uriIndex + 1 < args.length && args[uriIndex + 1] instanceof String[]) {
            return uriIndex + 1;
        }
        return -1;
    }

    private static String safeAuthority(Uri uri) {
        try {
            String authority = uri.getAuthority();
            return authority == null ? "" : authority;
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isMediaAuthority(String authority) {
        return "media".equals(authority) || authority.startsWith("media.")
                || "com.android.providers.media.documents".equals(authority);
    }

    private static boolean isContactsAuthority(String authority) {
        return "com.android.contacts".equals(authority) || "contacts".equals(authority);
    }

    private static String contactFilterColumn(String path) {
        if (path == null) return "contact_id";
        String lower = path.toLowerCase();
        if (lower.contains("/data") || lower.contains("/phone") || lower.contains("/email")) {
            return "contact_id";
        }
        if (lower.startsWith("/contacts") && !lower.contains("/data")) {
            return "_id";
        }
        return "contact_id";
    }

    private static boolean isBlankDataSource(PrivacyConfig config, String authority, String path) {
        if (config == null) return false;
        if (config.blankCallLog && ("call_log".equals(authority)
                || "com.android.calllogbackup".equals(authority)
                || authority.endsWith(".calllog"))) {
            return true;
        }
        if (config.blankSms && ("sms".equals(authority) || "mms".equals(authority)
                || "sms-sandbox".equals(authority) || authority.endsWith(".sms"))) {
            return true;
        }
        if (config.blankCalendar && ("com.android.calendar".equals(authority)
                || "calendar".equals(authority) || authority.endsWith(".calendar"))) {
            return true;
        }
        return false;
    }
}
