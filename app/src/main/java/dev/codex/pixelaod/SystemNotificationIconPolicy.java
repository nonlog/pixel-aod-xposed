package dev.codex.pixelaod;

import java.util.Locale;

final class SystemNotificationIconPolicy {
    static final String OPLUS_OTA_PACKAGE = "com.oplus.ota";
    static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    static final String PHONE_SERVICES_PACKAGE = "com.android.phone";
    static final String OPLUS_DND_CHANNEL = "channel_dnd_notice";
    static final int OPLUS_DND_NOTIFICATION_ID = 10001;
    static final float OPLUS_DND_VISUAL_SCALE = 1.22f;

    private SystemNotificationIconPolicy() {
    }

    static boolean usesBundledSystemUpdateIcon(String packageName) {
        return OPLUS_OTA_PACKAGE.equals(packageName);
    }

    /**
     * Framework and SystemUI status glyphs are alpha templates; their RGB channels may hold
     * placeholder colors (for example magenta) that must never be shown.
     */
    static boolean isPlatformTemplateIcon(String packageName, String resourceName) {
        if (!"android".equals(packageName) && !SYSTEMUI_PACKAGE.equals(packageName)) {
            return false;
        }
        String resource = normalize(resourceName);
        return resource.startsWith("android:") || resource.startsWith(SYSTEMUI_PACKAGE + ":");
    }

    static boolean isPhoneServicesPackage(String packageName) {
        return PHONE_SERVICES_PACKAGE.equals(packageName);
    }

    static boolean isPhoneServicesNoSim(String packageName, String notificationText,
            String resourceName) {
        if (!isPhoneServicesPackage(packageName)) {
            return false;
        }
        String text = normalize(notificationText);
        String resource = normalize(resourceName).replace('-', '_');
        if (resource.contains("no_sim")
                || resource.contains("nosim")
                || resource.contains("sim_off")
                || resource.contains("sim_disabled")
                || resource.contains("sim_missing")) {
            return true;
        }
        if (text.contains("no sim") || text.contains("no sim card")) {
            return true;
        }
        return text.contains("sim card")
                && (text.contains("not installed")
                        || text.contains("not detected")
                        || text.contains("missing")
                        || text.contains("insert"));
    }

    static boolean isOplusDndNotice(String packageName, String channelId, int notificationId) {
        return SYSTEMUI_PACKAGE.equals(packageName)
                && (OPLUS_DND_CHANNEL.equals(channelId)
                        || notificationId == OPLUS_DND_NOTIFICATION_ID);
    }

    static float visualScaleFor(String packageName, String channelId, int notificationId) {
        return isOplusDndNotice(packageName, channelId, notificationId)
                ? OPLUS_DND_VISUAL_SCALE : 1f;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.US);
    }

    /**
     * Largest inset that can be cut from every side of a square ARGB icon without touching a
     * visible pixel; faint shadow pixels do not count. Zero for an empty icon.
     */
    static int uniformTransparentInset(int[] argb, int size) {
        int inset = size;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if ((argb[y * size + x] >>> 24) >= 128) {
                    inset = Math.min(inset, Math.min(Math.min(x, y),
                            Math.min(size - 1 - x, size - 1 - y)));
                }
            }
        }
        return inset == size ? 0 : inset;
    }
}
