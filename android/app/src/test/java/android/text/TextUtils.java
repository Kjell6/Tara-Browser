package android.text;

/**
 * Stands in for the stub in android.jar, whose isEmpty always answers false:
 * Play Billing checks its purchase parameters with it.
 */
public final class TextUtils {
    private TextUtils() {}

    public static boolean isEmpty(CharSequence text) {
        return text == null || text.length() == 0;
    }
}
