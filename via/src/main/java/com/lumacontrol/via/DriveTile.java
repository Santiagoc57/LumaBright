package com.lumacontrol.via;

import android.content.ComponentName;
import android.content.Context;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick Settings tile: tap to start/stop driving mode. */
public class DriveTile extends TileService {
    static void refresh(Context c) { try { requestListeningState(c, new ComponentName(c, DriveTile.class)); } catch (Exception ignored) {} }
    @Override public void onStartListening() { paint(); }
    @Override public void onClick() {
        if (DriveService.running) DriveService.stop(this); else DriveService.start(this);
        getQsTile().setState(DriveService.running ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE); getQsTile().updateTile();
    }
    private void paint() {
        Tile t = getQsTile(); if (t == null) return;
        t.setState(DriveService.running ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setLabel("Cámaras"); t.updateTile();
    }
}
