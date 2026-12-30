package com.mughni.jagatv;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

/** Device admin used only for force-lock / sleep. */
public class GuardDeviceAdminReceiver extends DeviceAdminReceiver {
    @Override
    public void onEnabled(Context context, Intent intent) {
        Toast.makeText(context.getApplicationContext(), "Admin perangkat JagaTV aktif.", Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDisabled(Context context, Intent intent) {
        Toast.makeText(context.getApplicationContext(), "Admin perangkat JagaTV dinonaktifkan.", Toast.LENGTH_SHORT).show();
    }
}
