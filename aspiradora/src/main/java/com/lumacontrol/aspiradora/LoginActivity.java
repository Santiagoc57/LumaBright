package com.lumacontrol.aspiradora;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.webkit.CookieManager;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import static com.lumacontrol.aspiradora.Ui.*;

/**
 * Xiaomi's own sign-in page, inside the app. The person types their account there (with any code or captcha Xiaomi asks);
 * when Xiaomi sets its passToken cookie we take that cookie and close. The password is never read by the app.
 */
public class LoginActivity extends Activity {
    static final String START = "https://account.xiaomi.com/pass/serviceLogin?sid=xiaomiio&_locale=es_ES";
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean done;
    private TextView status;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.dens = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(BG);
        LinearLayout col = new LinearLayout(this); col.setOrientation(LinearLayout.VERTICAL); col.setBackgroundColor(BG);
        TextView t = text(this, "Entra con tu cuenta de Xiaomi", 22, INK, SANS_MED); t.setPadding(dp(20), dp(20), dp(20), 0);
        col.addView(t);
        status = text(this, "Es la página de Xiaomi: la clave va directo a ellos. La app solo guarda la sesión para hablar con la aspiradora fuera de casa.", 13, MUTED, SANS);
        status.setPadding(dp(20), dp(6), dp(20), dp(12));
        col.addView(status);
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(true); w.getSettings().setDomStorageEnabled(true);
        CookieManager cm = CookieManager.getInstance(); cm.setAcceptCookie(true); cm.setAcceptThirdPartyCookies(w, true);
        cm.removeAllCookies(v -> w.loadUrl(START));
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView v, String url) { check(); }
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap f) { check(); }
        });
        col.addView(w, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(col);
    }

    private void check() {
        if (done) return;
        String ck = CookieManager.getInstance().getCookie("https://account.xiaomi.com");
        if (ck == null || !ck.contains("passToken=") || !ck.contains("userId=")) return;
        done = true;
        status.setText("Sesión iniciada. Buscando tu aspiradora…"); status.setTextColor(SAGE);
        new Thread(() -> {
            String msg; boolean ok;
            try { msg = "Conectada por internet: " + Cloud.of(this).finishLogin(ck); ok = true; }
            catch (Exception e) { msg = e.getMessage() != null ? e.getMessage() : "No se pudo terminar"; ok = false; }
            String m = msg; boolean fine = ok;
            h.post(() -> {
                CookieManager.getInstance().removeAllCookies(null);
                Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                setResult(fine ? RESULT_OK : RESULT_CANCELED); finish();
            });
        }).start();
    }
}
