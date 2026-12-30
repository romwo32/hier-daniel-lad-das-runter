package com.hbrs;

import android.os.SystemClock;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import androidx.camera.core.ImageAnalysis;

import java.util.concurrent.Executor;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

// Die Welt erhält nur decodierte Pakete und liefert Kamerabilder mit Blickrichtung.
// Sie kennt weder die Ballmessung noch die Fahrbefehle der Automatik.
final class Fahrversuch implements BildQuelle, Runnable {
    final Testfeld welt = new Testfeld();
    final FeldAnsicht feld;
    final LinearLayout ansicht;
    private final Button sichtbar;
    private ImageAnalysis.Analyzer analyse;
    private Executor arbeit;
    private boolean aktiv, beschaeftigt;
    private long letzterSchritt, letztesBild;

    Fahrversuch(MainActivity2 app) {
        ansicht = new LinearLayout(app);
        ansicht.setOrientation(LinearLayout.VERTICAL);
        sichtbar = new Button(app);
        sichtbar.setId(R.id.sim_ball);
        sichtbar.setText("Ball aus");
        sichtbar.setAllCaps(false);
        feld = new FeldAnsicht(app, welt, () -> sichtbar.setText("Ball aus"));
        feld.setId(R.id.sim_feld);
        ansicht.addView(feld, MATCH_PARENT, WRAP_CONTENT);

        LinearLayout zeile = new LinearLayout(app);
        sichtbar.setOnClickListener(v -> {
            welt.sichtbar = !welt.sichtbar;
            feld.invalidate();
            sichtbar.setText(welt.sichtbar ? "Ball aus" : "Ball ein");
        });
        CheckBox stoerung = new CheckBox(app);
        stoerung.setId(R.id.sim_stoerung);
        stoerung.setText("Störobjekte");
        stoerung.setOnCheckedChangeListener((v, an) -> welt.stoerobjekte = an);
        Button reset = new Button(app);
        reset.setText("Startbild");
        reset.setAllCaps(false);
        reset.setOnClickListener(v -> {
            welt.reset();
            feld.spurLoeschen();
            feld.invalidate();
            sichtbar.setText("Ball aus");
        });
        zeile.addView(sichtbar);
        zeile.addView(stoerung, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        zeile.addView(reset);
        ansicht.addView(zeile, MATCH_PARENT, WRAP_CONTENT);
    }

    @Override public boolean brauchtKamerazugriff() { return false; }
    @Override public double richtung() { return welt.richtung; }

    @Override public void starten(Executor executor, ImageAnalysis.Analyzer analyzer,
                                  Runnable bereit, Runnable fehler) {
        arbeit = executor;
        analyse = analyzer;
        bereit.run();
        fortsetzen();
    }

    @Override public void pausieren() {
        aktiv = false;
        feld.removeCallbacks(this);
    }

    @Override public void fortsetzen() {
        if (aktiv || analyse == null) return;
        aktiv = true;
        letzterSchritt = SystemClock.elapsedRealtime();
        feld.post(this);
    }

    @Override public void stoppen() {
        pausieren();
        analyse = null;
        arbeit = null;
    }

    @Override public void run() {
        if (!aktiv) return;
        long jetzt = SystemClock.elapsedRealtime();
        if (welt.m1 != 0 || welt.m4 != 0) {
            welt.bewegen(Math.min(80, jetzt - letzterSchritt) * 0.001);
            feld.invalidate();
        }
        letzterSchritt = jetzt;
        if (!beschaeftigt && jetzt - letztesBild >= 80) {
            letztesBild = jetzt;
            beschaeftigt = true;
            Kamerabild bild = new Kamerabild(welt.kamerabild());
            ImageAnalysis.Analyzer empfaenger = analyse;
            arbeit.execute(() -> {
                try {
                    empfaenger.analyze(bild);
                } finally {
                    feld.post(() -> beschaeftigt = false);
                }
            });
        }
        // Die Kamera liefert auch dann neue Bilder, wenn der Emulator gerade
        // keinen Display-Frame zeichnet. Der Bild-Timeout der App bleibt aktiv.
        feld.postDelayed(this, 40);
    }
}
