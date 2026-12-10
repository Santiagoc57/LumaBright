package com.lumacontrol.via;

import android.bluetooth.BluetoothDevice;
import android.content.*;
import java.util.*;

/** Your car's Bluetooth connects → driving mode starts; it disconnects → it stops (with the trip summary). */
public class CarReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        Set<String> cars = Cams.prefs(c).getStringSet("cars", Collections.emptySet());
        if (!cars.contains(d.getAddress())) return;
        try {
            if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction())) { if (!DriveService.running) DriveService.start(c, "car"); }
            else if ("car".equals(DriveService.by(c))) DriveService.stop(c);
        } catch (Exception ignored) {}
    }
}
