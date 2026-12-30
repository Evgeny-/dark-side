package io.evgeny.darkside;

import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick settings tile: tap toggles dimming, long press opens the app. */
public class DimTile extends TileService {

    static void refresh(Context context) {
        requestListeningState(context, new ComponentName(context, DimTile.class));
    }

    @Override
    public void onStartListening() {
        show();
    }

    @Override
    public void onClick() {
        if (!DimService.isRunning()) {
            openApp();
            return;
        }
        DimState state = new DimState(this);
        state.setOn(!state.isOn());
        show();
    }

    private void show() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean on = DimService.isRunning() && new DimState(this).isOn();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.tile_label));
        tile.setSubtitle(on ? new DimState(this).level() + "%" : null);
        tile.updateTile();
    }

    @SuppressWarnings("deprecation")
    private void openApp() {
        Intent intent = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                    PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
