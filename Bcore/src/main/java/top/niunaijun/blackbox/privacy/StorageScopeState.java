package top.niunaijun.blackbox.privacy;

import java.util.HashSet;
import java.util.Set;

/**
 * Remembers which MediaStore ids were actually returned by a scoped query in this process.
 *
 * <p>Row filtering alone is not enough: an app could guess a media id and call
 * {@code ContentResolver.openInputStream(content://media/.../<id>)} without querying. The provider
 * proxy checks this set before opening a media file, so only rows the user mapped (and that were
 * handed to the app) can be opened through a content URI.</p>
 */
public final class StorageScopeState {

    private static final Set<Long> sAllowedMediaIds = new HashSet<>();

    private StorageScopeState() {
    }

    public static synchronized void allow(long id) {
        sAllowedMediaIds.add(id);
    }

    public static synchronized boolean isAllowed(long id) {
        return sAllowedMediaIds.contains(id);
    }

    public static synchronized void reset() {
        sAllowedMediaIds.clear();
    }
}
