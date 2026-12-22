package com.lumacontrol.aspiradora;

import android.service.quicksettings.TileService;

/** Quick Settings button: tap to start or pause; shows the last known state. */
public class QuickTile extends TileService {
    @Override public void onStartListening() { paint(); }
    @Override public void onClick() {
        Act.run(getApplicationContext(), "toggle", 0);
        android.service.quicksettings.Tile t = getQsTile();
        if (t != null) { t.setSubtitle("Enviando…"); t.updateTile(); }
    }
    private void paint() {
        android.service.quicksettings.Tile t = getQsTile(); if (t == null) return;
        android.content.SharedPreferences p = Home.prefs(this);
        t.setLabel("Aspiradora");
        t.setSubtitle(p.getString("lastText", "Toca para limpiar"));
        t.setState(p.getBoolean("lastRun", false) ? android.service.quicksettings.Tile.STATE_ACTIVE : android.service.quicksettings.Tile.STATE_INACTIVE);
        t.updateTile();
    }
}
