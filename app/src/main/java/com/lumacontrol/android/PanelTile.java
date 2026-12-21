package com.lumacontrol.android;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile that opens Luma Panel (closes the system shade first). */
public class PanelTile extends TileService {
    @Override public void onStartListening() {
        Tile t = getQsTile(); if (t == null) return;
        t.setState(PanelService.instance != null || BankMode.active(this) ? Tile.STATE_INACTIVE : Tile.STATE_UNAVAILABLE);
        t.setLabel("Luma Panel");
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(BankMode.active(this) ? "Modo banco · toca para activar" : null);
        t.updateTile();
    }
    @Override public void onClick() {
        PanelService p = PanelService.instance;
        if (p != null) { p.openFromTile(); return; }
        if (BankMode.active(this)) { BankMode.off(this); return; }
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 6, i, PendingIntent.FLAG_IMMUTABLE));
        else startActivityAndCollapse(i);
    }
}
