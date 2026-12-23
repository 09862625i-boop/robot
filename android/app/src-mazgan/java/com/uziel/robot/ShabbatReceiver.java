package com.uziel.robot;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import java.util.ArrayList;

// Shabbat clock: when a timer's time arrives, sends ON (with the room's saved settings) or OFF, then sets the next time.
public class ShabbatReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if ("com.uziel.mazgan.TIMER".equals(a)) {
            int idx = intent.getIntExtra("idx", -1);
            ArrayList<Store.Timer> l = Store.timers(c);
            if (idx >= 0 && idx < l.size() && l.get(idx).on) {
                Store.Timer t = l.get(idx);
                IrCodes.State s = Store.state(c, t.room);
                s.power = t.turnOn;
                // send twice, a moment apart, to be safe
                IrCodes.send(c, Store.roomType(c, t.room), s, IrCodes.K_POWER);
                try { Thread.sleep(700); } catch (InterruptedException ignored) { }
                IrCodes.send(c, Store.roomType(c, t.room), s, IrCodes.K_POWER);
                Store.saveState(c, t.room, s);
            }
        }
        // after a timer, after restart, or after a time change: set all timers again
        Store.scheduleAll(c);
    }
}
