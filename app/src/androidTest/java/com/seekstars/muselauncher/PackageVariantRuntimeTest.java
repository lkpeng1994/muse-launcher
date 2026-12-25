package com.seekstars.muselauncher;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;

/** Verify the installed APK, not just the Gradle property used to build it. */
@RunWith(AndroidJUnit4.class)
public class PackageVariantRuntimeTest {
    @Test public void packageLabelLauncherAndProviderMatchExistingInstallations() throws Exception {
        Context ctx = AndroidTestSupport.targetContext();
        PackageManager pm = ctx.getPackageManager();
        String expectedId = BuildConfig.SIDE_BY_SIDE
                ? "com.seekstars.muselauncher.quota" : "com.seekstars.muselauncher";
        assertEquals(expectedId, ctx.getPackageName());
        assertEquals(ctx.getString(R.string.app_name),
                pm.getApplicationLabel(ctx.getApplicationInfo()).toString());
        Intent launch = pm.getLaunchIntentForPackage(expectedId);
        assertNotNull(launch);
        assertEquals(MainActivity.class.getName(), launch.getComponent().getClassName());
        ProviderInfo provider = pm.resolveContentProvider(expectedId + ".fileprovider", 0);
        assertNotNull(provider);
        assertEquals(expectedId, provider.packageName);
        PackageInfo info = pm.getPackageInfo(expectedId, PackageManager.GET_PERMISSIONS);
        List<String> permissions = info.requestedPermissions == null
                ? Collections.emptyList() : Arrays.asList(info.requestedPermissions);
        assertFalse(permissions.contains(Manifest.permission.REQUEST_INSTALL_PACKAGES));
        assertTrue(permissions.contains(Manifest.permission.POST_NOTIFICATIONS));
        assertTrue(permissions.contains(Manifest.permission.ACCESS_NETWORK_STATE));
    }
}
