package com.lumacontrol.android;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: toggles brightness control without opening the app. */
public class LumaTile extends TileService {
    @Override public void onStartListening() { refresh(BrightnessService.running); }
    @Override public void onClick() {
        boolean on = !BrightnessService.running;
        if (on && !Settings.System.canWrite(this)) { openApp(); return; }
        try { BrightnessService.setEnabled(this, on); refresh(on); }
        catch (RuntimeException e) { openApp(); }
    }
    private void openApp() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34)
            startActivityAndCollapse(PendingIntent.getActivity(this, 3, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }
    private void refresh(boolean on) {
        Tile t = getQsTile(); if (t == null) return;
        t.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Luma");
        t.updateTile();
    }
}
