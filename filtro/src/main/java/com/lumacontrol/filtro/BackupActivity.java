package com.lumacontrol.filtro;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;

/** Copia de seguridad: save everything in one locked file, or bring it back (also on another phone). */
public class BackupActivity extends Ui {
    private static final int SAVE = 71, OPEN = 72, WEEK = 73, CLOUD = 74;
    private LinearLayout col; private boolean busy;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView sv = new ScrollView(this); sv.setBackgroundColor(BG); col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(16), dp(52), dp(16), dp(60)); sv.addView(col); setContentView(sv); home();
    }
    private void home() {
        busy = false; col.removeAllViews(); col.addView(largeTitle("Copia de seguridad")); long t = Media.prefs(this).getLong("lastBackup", 0); int v = Vault.list(this).size(), risk = Backup.vaultAtRisk(this);
        col.addView(text(t == 0 ? "Todavía no has hecho ninguna." : "Última: " + new java.text.SimpleDateFormat("d 'de' MMMM yyyy, h:mm a", new Locale("es")).format(new Date(t)), 15, t == 0 ? RED : MUTED, true), lp(-1, -2, 6));
        if (risk > 0) { TextView w = text((risk == 1 ? "1 elemento de la bóveda solo existe" : risk + " elementos de la bóveda solo existen") + " en este celular.", 14, RED, true); w.setPadding(dp(16), dp(12), dp(16), dp(12)); w.setBackground(round(RED2, 18)); col.addView(w, lp(-1, -2, 14)); }
        TextView s = button("Hacer copia", ACC, 0xffffffff); s.setOnClickListener(x -> { if (ready()) pick(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, "Luma-Filtro-" + new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date()) + ".luma"), SAVE); }); col.addView(s, lp(-1, -2, 20));
        TextView wk = button("Copia automática cada semana", CARD, FG); wk.setOnClickListener(x -> weekly()); col.addView(wk, lp(-1, -2, 10));
        col.addView(text(Weekly.state(this), 14, Weekly.bad(this) ? RED : MUTED, false), lp(-1, -2, 6));
        TextView cl = button("Copia semanal en Google Drive", CARD, FG); cl.setOnClickListener(x -> cloud()); col.addView(cl, lp(-1, -2, 10));
        col.addView(text(Cloud.state(this), 14, Cloud.bad(this) ? RED : MUTED, false), lp(-1, -2, 6));
        TextView r = button("Recuperar una copia", CARD, FG); r.setOnClickListener(x -> { if (ready()) pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), OPEN); }); col.addView(r, lp(-1, -2, 10));
        col.addView(caption("Qué guarda")); col.addView(text("Personas y mascotas con sus nombres, reglas, lo que aprendió de ti, el análisis de tus fotos, los álbumes por chat y los ajustes." + (v > 0 ? " También la bóveda (" + v + "), si quieres." : ""), 14.5f, FG, false));
        col.addView(caption("Qué no guarda")); col.addView(text("Las fotos que están fuera de la bóveda, ni la papelera. Para esas usa Google Fotos o copia la carpeta del celular.", 14.5f, FG, false));
        col.addView(caption("Importante")); col.addView(text("Guárdala fuera de este celular, por ejemplo en Drive. Va cifrada con tu contraseña: si la olvidas, nadie puede abrirla, ni yo.", 14.5f, FG, false));
    }
    private boolean ready() { if (busy) return false; if (Jobs.busy()) { Toast.makeText(this, "Espera a que termine el análisis, o páusalo", Toast.LENGTH_LONG).show(); return false; } return true; }
    private void pick(Intent i, int code) { try { startActivityForResult(i, code); } catch (Exception e) { Toast.makeText(this, "No hay app de archivos", Toast.LENGTH_LONG).show(); } }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d); if ((req != SAVE && req != OPEN && req != WEEK && req != CLOUD) || res != RESULT_OK || d == null || d.getData() == null) return; if (req == WEEK || req == CLOUD) askWeek(d.getData(), req == CLOUD); else if (req == SAVE) askNew(d.getData()); else askOld(d.getData());
    }
    private EditText field(String hint) { EditText e = new EditText(this); e.setHint(hint); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); return e; }
    private static char[] chars(EditText e) { char[] c = new char[e.length()]; e.getText().getChars(0, c.length, c, 0); return c; }
    private void askNew(Uri u) {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(8), dp(22), 0); EditText a = field("Contraseña (8 o más)"), b = field("Repítela"); f.addView(a); f.addView(b);
        int v = Vault.list(this).size(); CheckBox cb = new CheckBox(this); cb.setText("Incluir la bóveda (" + v + ")"); cb.setChecked(true); if (v > 0) f.addView(cb);
        f.addView(text("Anótala: no hay forma de recuperarla.", 13, RED, true), lp(-1, -2, 8));
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Contraseña de la copia").setView(f).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", (x, w) -> drop(u)).setOnCancelListener(x -> drop(u)).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> { char[] p = chars(a), q = chars(b); boolean eq = Arrays.equals(p, q); Arrays.fill(q, '0'); if (p.length < 8) { a.setError("Mínimo 8"); return; } if (!eq) { b.setError("No coincide"); return; } d.dismiss(); boolean vault = v > 0 && cb.isChecked(); if (vault) Vault.unlock(this, "Incluir la bóveda en la copia", () -> save(u, p, true), () -> { drop(u); Toast.makeText(this, "No se hizo la copia", Toast.LENGTH_LONG).show(); }); else save(u, p, false); });
    }
    private void weekly() {
        if (!Weekly.on(this)) { if (ready()) Weekly.pick(this, WEEK); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Copia automática").setItems(new String[]{"Cambiar de carpeta", "Apagar"}, (d, w) -> { if (w == 1) { Weekly.off(this); home(); } else if (ready()) Weekly.pick(this, WEEK); }).show();
    }
    private void cloud() {
        if (!Cloud.on(this)) { if (ready()) new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Copia en Google Drive").setMessage("Se abre el selector de archivos: toca ☰ arriba, elige Drive y luego «Guardar».\n\nCada semana reemplazo ese mismo archivo.").setPositiveButton("Elegir", (d, w) -> Cloud.pick(this, CLOUD)).setNegativeButton("Cancelar", null).show(); return; }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Copia en Google Drive").setItems(new String[]{"Guardar ahora", "Elegir otro archivo", "Apagar"}, (d, w) -> {
            if (w == 2) { Cloud.off(this); home(); }
            else if (ready()) { if (w == 1) Cloud.pick(this, CLOUD); else { working("Haciendo la copia"); new Thread(() -> clouded(Cloud.save(this, true) ? null : "No pude guardar en Drive")).start(); } }
        }).show();
    }
    private void clouded(String bad) { runOnUiThread(() -> { if (isDestroyed()) return; home(); Toast.makeText(this, bad == null ? "Copia guardada en Drive" : bad, Toast.LENGTH_LONG).show(); }); }
    private void askWeek(Uri u, boolean drive) {
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(22), dp(8), dp(22), 0); EditText a = field("Contraseña (8 o más)"), b = field("Repítela"); f.addView(a); f.addView(b);
        f.addView(text("Anótala: no hay forma de recuperarla.", 13, RED, true), lp(-1, -2, 8)); f.addView(text("La bóveda no va: necesita tu huella. Para ella, haz la copia a mano.", 13, MUTED, false), lp(-1, -2, 6));
        AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Contraseña de la copia semanal").setView(f).setPositiveButton("Guardar", null).setNegativeButton("Cancelar", (x, w) -> { if (drive) drop(u); }).setOnCancelListener(x -> { if (drive) drop(u); }).show();
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> { char[] p = chars(a), q = chars(b); boolean eq = Arrays.equals(p, q); Arrays.fill(q, '0'); if (p.length < 8) { a.setError("Mínimo 8"); return; } if (!eq) { b.setError("No coincide"); return; } d.dismiss();
            working("Haciendo la copia");
            if (drive) { new Thread(() -> { String bad = "No pude guardar en Drive"; try { Weekly.pass(this, p); bad = Cloud.chosen(this, u); } catch (Throwable ignored) { } finally { Arrays.fill(p, '0'); } clouded(bad); }).start(); return; }
            new Thread(() -> { boolean ok = false; try { Weekly.pass(this, p); ok = Weekly.chosen(this, u); } catch (Throwable ignored) { } finally { Arrays.fill(p, '0'); }
                boolean k = ok; runOnUiThread(() -> { if (isDestroyed()) return; home(); Toast.makeText(this, k ? "Copia guardada. Haré una cada semana" : "No pude guardar en esa carpeta", Toast.LENGTH_LONG).show(); }); }).start(); });
    }
    private void askOld(Uri u) {
        LinearLayout f = new LinearLayout(this); f.setPadding(dp(22), dp(8), dp(22), 0); EditText a = field("Contraseña de la copia"); f.addView(a, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("¿Recuperar esta copia?").setMessage("Reemplaza lo que Luma Clean sabe ahora (personas, mascotas, reglas, análisis y ajustes). No borra ninguna foto, y lo de la bóveda se suma a lo que ya tengas. La app se reinicia al terminar.").setView(f)
            .setPositiveButton("Recuperar", (x, w) -> { char[] p = chars(a); Vault.unlock(this, "Recuperar la copia", () -> bring(u, p), () -> Toast.makeText(this, "No se recuperó nada", Toast.LENGTH_LONG).show()); }).setNegativeButton("Cancelar", null).show();
    }
    private TextView working(String title) { busy = true; col.removeAllViews(); col.addView(largeTitle(title)); TextView s = text("No cierres esta pantalla.", 15, MUTED, false); col.addView(s, lp(-1, -2, 8)); col.addView(new ProgressBar(this), lp(-2, -2, 24)); return s; }
    @Override public void onBackPressed() { if (busy) Toast.makeText(this, "Ya casi: no cierres esta pantalla", Toast.LENGTH_SHORT).show(); else super.onBackPressed(); }
    private boolean again() { // the vault key only works 2 minutes after your fingerprint
        java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1); boolean[] ok = new boolean[1]; runOnUiThread(() -> Vault.unlock(this, "Seguir con la bóveda", () -> { ok[0] = true; l.countDown(); }, l::countDown)); try { l.await(); } catch (InterruptedException e) { return false; } return ok[0];
    }
    private void save(Uri u, char[] p, boolean vault) {
        TextView s = working("Haciendo la copia"); long at = System.currentTimeMillis();
        new Thread(() -> { String msg; boolean ok = false; try { int[] r; try (OutputStream o = getContentResolver().openOutputStream(u, "wt")) { if (o == null) throw new IOException("No se pudo escribir ahí"); r = Backup.write(this, o, p, vault, this::again, x -> runOnUiThread(() -> s.setText(x))); }
                runOnUiThread(() -> s.setText("Comprobando que se puede abrir…")); try (InputStream i = getContentResolver().openInputStream(u)) { Backup.check(i, p, r[1]); }
                android.content.SharedPreferences.Editor e = Media.prefs(this).edit().putLong("lastBackup", at); if (vault && r[2] == 0) e.putLong("lastVaultBackup", at); e.apply(); ok = true;
                msg = "La abrí con tu contraseña y está completa." + (vault ? "\n\nBóveda: " + r[1] + (r[2] > 0 ? " guardados y " + r[2] + " que NO se pudieron leer (no están en la copia)." : " guardados.") : "") + "\n\nSi la guardaste en este celular, pásala a Drive o a tu computador.";
            } catch (Throwable e) { msg = e instanceof OutOfMemoryError ? "Se acabó la memoria" : String.valueOf(e.getMessage()); drop(u); } finally { Arrays.fill(p, '0'); }
            String m = msg; boolean k = ok; runOnUiThread(() -> { if (isDestroyed()) return; home(); new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle(k ? "Copia lista ✓" : "No se hizo la copia").setMessage(m).setPositiveButton("Entendido", null).show(); }); }).start();
    }
    private void bring(Uri u, char[] p) {
        TextView s = working("Recuperando");
        new Thread(() -> { try { int[] r; try (InputStream i = getContentResolver().openInputStream(u)) { r = Backup.restore(this, i, p, this::again, x -> runOnUiThread(() -> s.setText(x))); }
                Media.prefs(this).edit().putString("restoreMsg", "Reconocí " + number(r[0]) + " de " + number(r[1]) + " fotos analizadas en este celular." + (r[2] > 0 ? "\n\nBóveda: " + r[2] + " recuperados." : "") + (r[0] < r[1] ? "\n\nLas demás no están aquí, o cambiaron de nombre o tamaño." : "") + (Meaning.ready(this) ? "" : "\n\nPara buscar por significado, descarga el modelo otra vez en Analizar.")).commit();
                startActivity(Intent.makeRestartActivityTask(new android.content.ComponentName(this, MainActivity.class))); Runtime.getRuntime().exit(0); // everything in memory is from before
            } catch (Throwable e) { String m = e instanceof OutOfMemoryError ? "Se acabó la memoria" : String.valueOf(e.getMessage()); runOnUiThread(() -> { if (isDestroyed()) return; home(); new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("No se recuperó").setMessage(m + ".\n\nTodo sigue como estaba.").setPositiveButton("Entendido", null).show(); }); } finally { Arrays.fill(p, '0'); } }).start();
    }
    /** The empty or half-made file doesn't stay around looking like a good copy. */
    private void drop(Uri u) { POOL.execute(() -> { try { DocumentsContract.deleteDocument(getContentResolver(), u); } catch (Exception ignored) {} }); }
}
