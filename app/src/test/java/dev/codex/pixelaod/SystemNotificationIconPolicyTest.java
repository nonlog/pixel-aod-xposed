package dev.codex.pixelaod;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SystemNotificationIconPolicyTest {
    @Test
    public void mapsOnlyTheConfirmedOplusOtaPackageToTheSystemUpdateGlyph() {
        assertTrue(SystemNotificationIconPolicy.usesBundledSystemUpdateIcon("com.oplus.ota"));
        assertFalse(SystemNotificationIconPolicy.usesBundledSystemUpdateIcon("com.android.systemui"));
        assertFalse(SystemNotificationIconPolicy.usesBundledSystemUpdateIcon("com.example.update"));
    }

    @Test
    public void identifiesPhoneServicesNoSimFromTextOrResourceName() {
        assertTrue(SystemNotificationIconPolicy.isPhoneServicesNoSim(
                "com.android.phone", "Mobile network No SIM card installed", ""));
        assertTrue(SystemNotificationIconPolicy.isPhoneServicesNoSim(
                "com.android.phone", "", "com.android.phone:drawable/stat_sys_no_sim"));
        assertTrue(SystemNotificationIconPolicy.isPhoneServicesNoSim(
                "com.android.phone", "SIM card not detected", ""));
        assertFalse(SystemNotificationIconPolicy.isPhoneServicesNoSim(
                "com.android.phone", "Voicemail available", "stat_notify_voicemail"));
        assertFalse(SystemNotificationIconPolicy.isPhoneServicesNoSim(
                "com.example.phone", "No SIM card installed", "stat_sys_no_sim"));
    }

    @Test
    public void identifiesTheCurrentOplusDndNoticeForNativeGlyphMapping() {
        assertTrue(SystemNotificationIconPolicy.isOplusDndNotice(
                "com.android.systemui", "channel_dnd_notice", 10001));
        assertTrue(SystemNotificationIconPolicy.isOplusDndNotice(
                "com.android.systemui", "other", 10001));
        assertFalse(SystemNotificationIconPolicy.isOplusDndNotice(
                "android", "channel_dnd_notice", 10001));
        assertFalse(SystemNotificationIconPolicy.isOplusDndNotice(
                "com.android.systemui", "other", 42));
    }

    @Test
    public void visuallyCompensatesOnlyTheOplusDndGlyph() {
        assertEquals(1.22f, SystemNotificationIconPolicy.visualScaleFor(
                "com.android.systemui", "channel_dnd_notice", 10001), 0f);
        assertEquals(1f, SystemNotificationIconPolicy.visualScaleFor(
                "com.android.systemui", "other", 42), 0f);
        assertEquals(1f, SystemNotificationIconPolicy.visualScaleFor(
                "com.example.app", "channel_dnd_notice", 10001), 0f);
    }

    @Test
    public void platformStatusGlyphsAreTemplatesButAppIconsAreNot() {
        assertTrue(SystemNotificationIconPolicy.isPlatformTemplateIcon(
                "android", "android:drawable/stat_sys_adb"));
        assertTrue(SystemNotificationIconPolicy.isPlatformTemplateIcon(
                "com.android.systemui", "com.android.systemui:drawable/ic_screenshot"));
        assertFalse(SystemNotificationIconPolicy.isPlatformTemplateIcon(
                "com.beeper.android", "com.beeper.android:mipmap/ic_launcher_default"));
        assertFalse(SystemNotificationIconPolicy.isPlatformTemplateIcon("android", ""));
    }

    @Test
    public void trimsOnlyPaddingSharedByEverySide() {
        int[] icon = new int[8 * 8];
        assertEquals(0, SystemNotificationIconPolicy.uniformTransparentInset(icon, 8));
        icon[2 * 8 + 3] = 0xFF112233;
        icon[5 * 8 + 5] = 0xFF112233;
        icon[0] = 0x20000000; // shadow
        assertEquals(2, SystemNotificationIconPolicy.uniformTransparentInset(icon, 8));
        icon[4 * 8 + 7] = 0xFF112233;
        assertEquals(0, SystemNotificationIconPolicy.uniformTransparentInset(icon, 8));
    }
}
