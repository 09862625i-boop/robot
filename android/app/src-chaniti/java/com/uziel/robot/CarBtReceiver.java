package com.uziel.robot;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

// the phone just lost the car's bluetooth = the car was turned off → save the spot by itself
public class CarBtReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            String car = Spots.sp(c).getString("car", "");
            if (car.isEmpty()) return;
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (d == null || !car.equals(d.getAddress())) return;
            final PendingResult pr = goAsync();
            final Context ac = c.getApplicationContext();
            Spots.locate(ac, 8000, l -> {
                if (l != null) { Spots.add(ac, l, "אוטומטי"); try { Toast.makeText(ac, "🚗 החניה נשמרה אוטומטית", Toast.LENGTH_LONG).show(); } catch (Exception e) {} }
                pr.finish();
            });
        } catch (Exception e) {}
    }
}
