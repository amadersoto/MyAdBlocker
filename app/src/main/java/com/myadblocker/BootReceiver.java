package com.myadblocker;

import android.content.*;
import android.net.VpnService;
import android.os.Build;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        boolean enabled = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("boot", false);
        if (!enabled || VpnService.prepare(context) != null) return;
        Intent service = new Intent(context, BlockerService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service);
        else context.startService(service);
    }
}
