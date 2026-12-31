package com.uziel.robot;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 🎧 the chosen earpiece was switched on / disconnected – wakes EarService up (nothing runs while there is no earpiece). */
public class EarReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            String a = i.getAction();
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null || !EarService.on(c) || !d.getAddress().equals(EarService.sp(c).getString("addr", ""))) return;
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(a)) EarService.go(c, "UP");
            else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(a)) EarService.go(c, "DOWN");
        } catch (Throwable t) { EarService.info(c, "receiver: " + t); }
    }
}
