package com.hbrs;

import android.Manifest;
import android.app.Instrumentation;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runners.MethodSorters;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

// Nur die Eingaben und den Transport beobachten. Keine privaten Felder, keine
// künstlichen Treffer, keine direkten Aufrufe von Fahr- oder Messmethoden.
// CameraX zuletzt öffnen. Das Schließen der Emulator-Systemkamera kann die
// nachfolgenden Grafikframes systemweit länger als den Bild-Timeout blockieren.
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public final class BallSimulationTest {
    private final Instrumentation android = InstrumentationRegistry.getInstrumentation();
    private MainActivity2 app;
    private final List<Probe> pakete = new ArrayList<>();

    private static final class Probe {
        final VirtuellesBoard.Paket paket;
        final BallModus.Phase phase;
        final StackTraceElement[] aufruf = new Throwable().getStackTrace();

        Probe(VirtuellesBoard.Paket paket, BallModus.Phase phase) {
            this.paket = paket;
            this.phase = phase;
        }

        boolean aus(Class<?> klasse, String methode) {
            for (StackTraceElement zeile : aufruf) {
                if (zeile.getClassName().equals(klasse.getName())
                        && zeile.getMethodName().equals(methode)) return true;
            }
            return false;
        }

        boolean bewegt() { return paket.m1 != 0 || paket.m4 != 0; }
    }

    @Before public void starten() {
        app = (MainActivity2) android.startActivitySync(new Intent(android.getTargetContext(),
                MainActivity2.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        warten("Fenster", 8000, app::hasWindowFocus);
        android.runOnMainSync(() -> app.extras.beobachter =
                p -> pakete.add(new Probe(p, app.ballModus.phase())));
    }

    @After public void beenden() {
        if (app != null) android.runOnMainSync(app::finish);
    }

    private interface Pruefung { boolean ok(); }

    private void warten(String schritt, long dauer, Pruefung check) {
        long ende = SystemClock.elapsedRealtime() + dauer;
        AtomicBoolean ok = new AtomicBoolean();
        do {
            android.runOnMainSync(() -> ok.set(check.ok()));
            if (ok.get()) return;
            SystemClock.sleep(40);
        } while (SystemClock.elapsedRealtime() < ende);
        android.runOnMainSync(() -> fail(schritt + ": " + text(R.id.drive_state)
                + " / " + text(R.id.detection_result) + " / " + text(R.id.orb_monitor)));
    }

    private String text(int id) { return ((TextView) app.findViewById(id)).getText().toString(); }
    private boolean aktiv(int id) { return app.findViewById(id).isEnabled(); }
    private void klick(int id) {
        android.runOnMainSync(() -> {
            View taste = app.findViewById(id);
            assertTrue(taste.isShown());
            assertTrue(aktiv(id));
            if (taste instanceof android.widget.CompoundButton box) {
                boolean vorher = box.isChecked();
                box.performClick();
                assertNotEquals(vorher, box.isChecked());
            } else {
                assertTrue(taste.performClick());
            }
        });
    }

    private void simulation() {
        klick(R.id.open_fahrtest);
        warten("Kameravorschau", 12000, () -> aktiv(R.id.recalibrate));
        android.runOnMainSync(() -> {
            assertFalse(aktiv(R.id.reference));
            app.findViewById(R.id.reference).performClick();
            assertFalse(aktiv(R.id.follow_ball));
        });
        klick(R.id.recalibrate);
        warten("Ball mittig erkannt", 4000, () -> aktiv(R.id.reference));
    }

    private boolean ballWeiterWeg() {
        return text(R.id.detection_result).equals(
                app.getString(R.string.ball_far, app.getString(R.string.centered)));
    }

    @Test public void einmalEndetDauerverfolgungFaengtWiederAn() {
        simulation();
        klick(R.id.reference);
        klick(R.id.drive_once);
        android.runOnMainSync(() -> app.extras.versuch.welt.platzieren(145, 84));
        warten("Ball entfernt", 4000, this::ballWeiterWeg);
        klick(R.id.follow_ball);
        warten("Hinfahren", BallFahrt.COUNTDOWN_MS + 4000, () -> letzte().bewegt());
        warten("Am Ziel", 8000, () -> letzte().phase == BallModus.Phase.ZIEL_HALT);
        long halt = SystemClock.elapsedRealtime();
        warten("Beendet", BallFahrt.ZIELHALT_SEKUNDEN * 1000 + 3000,
                () -> text(R.id.drive_state).equals(app.getString(R.string.once_done)));
        android.runOnMainSync(() -> {
            assertTrue(letzte().paket.zeit - halt >= BallFahrt.ZIELHALT_SEKUNDEN * 1000 - 250);
            assertFalse(letzte().bewegt());
            app.extras.versuch.welt.platzieren(195, 84);
        });
        warten("Ball wieder entfernt", 4000, this::ballWeiterWeg);
        android.runOnMainSync(() -> assertEquals(BallModus.Phase.GESTOPPT, app.ballModus.phase()));
        klick(R.id.drive_continuous);
        klick(R.id.follow_ball);
        warten("Weiter verfolgen", BallFahrt.COUNTDOWN_MS + 4000, () -> letzte().bewegt());
        warten("Warten am Ziel", 8000, () -> letzte().phase == BallModus.Phase.ZIEL_HALT);
        SystemClock.sleep(BallFahrt.ZIELHALT_SEKUNDEN * 1000L + 500);
        android.runOnMainSync(() -> {
            assertEquals(BallModus.Phase.ZIEL_HALT, app.ballModus.phase());
            app.extras.versuch.welt.platzieren(240, 84);
        });
        warten("Wiederanfahrt", 3000, () -> letzte().bewegt());
        klick(R.id.stop);
    }

    @Test public void messungErforderlichUndKeineFahrtBeimVerschieben() {
        simulation();
        android.runOnMainSync(() -> {
            assertFalse(aktiv(R.id.follow_ball));
            // Auch ein programmgesteuerter Klick darf die Startsperre nicht umgehen.
            app.findViewById(R.id.follow_ball).performClick();
            assertEquals(BallModus.Phase.GESTOPPT, app.ballModus.phase());
        });
        klick(R.id.reference);
        warten("Freigabe", 2000, () -> aktiv(R.id.follow_ball));
        android.runOnMainSync(() -> app.extras.versuch.welt.platzieren(154, 84));
        warten("Neues Bild", 4000, this::ballWeiterWeg);
        android.runOnMainSync(() -> {
            assertEquals(BallModus.Phase.GESTOPPT, app.ballModus.phase());
            for (Probe probe : pakete) assertFalse(probe.bewegt());
        });
        klick(R.id.close_camera);
        android.runOnMainSync(() -> {
            assertFalse(app.verbunden());
            assertNull(app.extras.versuch);
            assertTrue(app.findViewById(R.id.open_camera).isShown());
        });
        simulation();
        android.runOnMainSync(() -> assertFalse(aktiv(R.id.follow_ball)));
    }

    @Test public void countdownUndMotorpaketeAusEchterBildpipeline() {
        simulation();
        klick(R.id.reference);
        android.runOnMainSync(() -> app.extras.versuch.welt.platzieren(164, 84));
        warten("Entfernter Ball", 4000, this::ballWeiterWeg);
        long start = SystemClock.elapsedRealtime();
        klick(R.id.follow_ball);
        warten("Erster Fahrbefehl", BallFahrt.COUNTDOWN_MS + 5000, () -> !pakete.isEmpty() && letzte().bewegt());
        android.runOnMainSync(() -> {
            assertEquals(BallModus.Phase.VERFOLGEN, letzte().phase);
            assertEquals(-BallFahrt.Befehl.GERADE.links, letzte().paket.m1);
            assertEquals(BallFahrt.Befehl.GERADE.rechts, letzte().paket.m4);
            assertEquals(letzte().paket.m1, app.extras.versuch.welt.m1);
            assertEquals(letzte().paket.m4, app.extras.versuch.welt.m4);
        });
        klick(R.id.sim_ball);
        warten("Suchdrehung", 3000, () -> letzte().phase == BallModus.Phase.SUCHE);
        klick(R.id.stop);
        android.runOnMainSync(() -> {
            boolean countdown = false, suche = false, fahrt = false;
            long ersteBewegung = -1;
            for (Probe p : pakete) {
                assertTrue(p.aus(MainActivity2.class, "motoren"));
                assertTrue(p.aus(VirtuellesBoard.class, "motorwerteBereit"));
                assertEquals(1, p.paket.daten[2]);
                assertEquals(2, p.paket.daten[4]);
                assertEquals(2, p.paket.daten[25]);
                assertEquals(tempo(p.paket.daten, 5), p.paket.m1);
                assertEquals(tempo(p.paket.daten, 26), p.paket.m4);
                if (p.phase == BallModus.Phase.EINSPANNEN) {
                    countdown = true;
                    assertFalse(p.bewegt());
                    assertTrue(p.aus(BallModus.class, "starten"));
                }
                if (p.paket.zeit < start + BallFahrt.COUNTDOWN_MS) assertFalse(p.bewegt());
                if (p.bewegt()) {
                    assertTrue(countdown);
                    if (ersteBewegung < 0) ersteBewegung = p.paket.zeit;
                    assertTrue(p.aus(BildAnalyse.class, "zeigeBild"));
                    assertTrue(p.aus(BallModus.class, "neuesBild"));
                    if (p.phase == BallModus.Phase.SUCHE) {
                        suche = true;
                        assertEquals(-150, p.paket.m1);
                        assertEquals(-150, p.paket.m4);
                    } else {
                        fahrt = true;
                        assertEquals(BallModus.Phase.VERFOLGEN, p.phase);
                        assertEquals(-350, p.paket.m1);
                        assertEquals(350, p.paket.m4);
                    }
                }
            }
            assertTrue(countdown && fahrt && suche);
            Log.i("ARP-Nachweis", "Erste Bewegung nach " + (ersteBewegung - start)
                    + " ms ab Startanforderung, " + pakete.size() + " Pakete geprüft");
            assertFalse(letzte().bewegt());
            assertEquals(BallModus.Phase.GESTOPPT, letzte().phase);
        });
    }

    private Probe letzte() { return pakete.get(pakete.size() - 1); }
    private static short tempo(byte[] daten, int index) {
        return (short) ((daten[index] & 255) | (daten[index + 1] << 8));
    }

    @Test public void nurStoerformenKeineKalibrierungUndSucheEndet() {
        simulation();
        klick(R.id.sim_stoerung);
        android.runOnMainSync(() -> assertTrue(app.extras.versuch.welt.stoerobjekte));
        klick(R.id.sim_ball);
        warten("Kein Ball", 3000, () -> text(R.id.detection_result).equals(app.getString(R.string.detection_none)));
        android.runOnMainSync(() -> {
            assertFalse(aktiv(R.id.reference));
            assertFalse(aktiv(R.id.follow_ball));
        });
        klick(R.id.sim_stoerung);
        klick(R.id.sim_ball);
        warten("Messung", 4000, () -> aktiv(R.id.reference));
        klick(R.id.reference);
        klick(R.id.sim_stoerung);
        klick(R.id.sim_ball);
        warten("Suche freigegeben", 4000, () -> aktiv(R.id.follow_ball));
        klick(R.id.follow_ball);
        warten("Suche", BallFahrt.COUNTDOWN_MS + 5000, () -> letzte().phase == BallModus.Phase.SUCHE);
        warten("Eine Runde", 18000, () -> text(R.id.drive_state).equals(app.getString(R.string.search_finished)));
        android.runOnMainSync(() -> {
            assertFalse(letzte().bewegt());
            assertEquals(BallModus.Phase.GESTOPPT, letzte().phase);
        });
    }

    @Test public void trockentestNutztCameraXOhneBluetooth() {
        boolean rueckkamera = new CameraXQuelle(app).verfuegbar();
        assumeTrue(!rueckkamera || app.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED);
        klick(R.id.virtual_orb);
        klick(R.id.open_camera);
        if (rueckkamera) {
            warten("CameraX", 15000, () -> ((ImageView) app.findViewById(R.id.processed_image)).getDrawable() != null);
        } else {
            android.runOnMainSync(() -> {
                assertEquals(app.getString(R.string.camera_missing), text(R.id.camera_status));
                assertFalse(app.findViewById(R.id.processed_image).isShown());
                assertFalse(aktiv(R.id.reference));
            });
        }
        android.runOnMainSync(() -> {
            assertNull(app.extras.versuch);
            assertTrue(app.verbunden());
            assertFalse(app.findViewById(R.id.connect).isShown());
            assertTrue(text(R.id.orb_monitor).contains("TROCKENTEST"));
            assertFalse(aktiv(R.id.follow_ball));
        });
        klick(R.id.close_camera);
        klick(R.id.virtual_orb);
        android.runOnMainSync(() -> {
            assertFalse(app.verbunden());
            assertTrue(app.findViewById(R.id.connect).isShown());
        });
    }
}
