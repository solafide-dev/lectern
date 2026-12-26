package com.lectern.app;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

/**
 * Lets a setup script turn the Home screen option on or off over USB:
 *   adb shell am broadcast -n com.lectern/.app.Setup --ez home true
 * Android won't let the shell switch an app's parts itself. Only the shell may send this:
 * the manifest asks for a permission that ordinary apps can't hold.
 */
public class Setup extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!intent.hasExtra("home")) return;
        context.getPackageManager().setComponentEnabledSetting(new ComponentName(context, "com.lectern.Home"),
            intent.getBooleanExtra("home", false) ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
        setResultCode(1);
    }
}
