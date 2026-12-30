package com.hbrs;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.CheckBox;

final class KameraEinstellungen {
    private final MainActivity2 app;
    private final SharedPreferences werte;
    boolean maske;

    KameraEinstellungen(MainActivity2 app) {
        this.app = app;
        werte = app.getSharedPreferences("kamera", Context.MODE_PRIVATE);
        maske = werte.getBoolean("maske", false);
        bildDrehen(werte.getBoolean("drehen", false));
    }

    private void bildDrehen(boolean drehen) {
        app.findViewById(R.id.processed_image).setRotation(drehen ? 180 : 0);
    }

    void oeffnen() {
        View dialog = app.getLayoutInflater().inflate(R.layout.camera_settings, null);
        CheckBox drehen = dialog.findViewById(R.id.upside_down);
        CheckBox grau = dialog.findViewById(R.id.show_mask);
        drehen.setChecked(werte.getBoolean("drehen", false));
        grau.setChecked(maske);
        new AlertDialog.Builder(app)
                .setTitle(R.string.camera_settings)
                .setView(dialog)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (fenster, taste) -> {
                    maske = grau.isChecked();
                    bildDrehen(drehen.isChecked());
                    werte.edit().putBoolean("drehen", drehen.isChecked())
                            .putBoolean("maske", maske).apply();
                }).show();
    }
}
