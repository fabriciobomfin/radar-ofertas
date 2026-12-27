package com.fabricio.radar;

import android.Manifest;
import android.app.Activity;
import android.animation.ValueAnimator;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Radar das Ofertas 3.0 — monitoramento das ofertas validadas, com
 * personalização, configurações e atualização pelo GitHub.
 */
public class MainActivity extends Activity {

    static final String SYNC_URL = Updater.REPO_BASE + "radar.json";
    static final String PREFS = "radar";
    static final String KEY_CACHE = "radar_json";

    // Preferências de personalização
    static final String P_THEME = "ui_theme";        // escuro | claro | sistema
    static final String P_ACCENT = "ui_accent";      // índice da cor
    static final String P_TEXT = "ui_text";          // 0 compacto 1 padrão 2 grande 3 maior
    static final String P_DENSITY = "ui_density";    // 0 confortável 1 compacto
    static final String P_CORNERS = "ui_corners";    // 0 arredondado 1 quadrado
    static final String P_SUMMARY = "ui_summary";
    static final String P_DIARY = "ui_diary";
    static final String P_ANIM = "ui_anim";
    static final String P_SORT = "ui_sort";          // nota | anuncios | variacao
    static final String P_FAV_ONLY = "ui_fav_only";
    static final String P_STATUS = "ui_status_filter";
    static final String P_FAVS = "favorites";
    static final String P_EXPANDED = "expanded";
    static final String P_LAST_SYNC = "last_sync";

    static final String[] ACCENT_NAMES = {"Vermelho", "Azul", "Verde", "Roxo", "Âmbar", "Rosa"};
    static final int[] ACCENTS = {
            Color.parseColor("#E5484D"), Color.parseColor("#3E7BFA"),
            Color.parseColor("#30A46C"), Color.parseColor("#8E6BFF"),
            Color.parseColor("#E8930C"), Color.parseColor("#E5488D")};

    static final int GREEN = Color.parseColor("#30A46C");
    static final int AMBER = Color.parseColor("#E8930C");
    static final int BLUE = Color.parseColor("#5B8DEF");
    static final int RED_SOFT = Color.parseColor("#E5484D");

    // Paleta ativa (recalculada a cada render)
    int cBg, cSurface, cSurface2, cLine, cText, cMuted, cFaint, cAccent;
    boolean dark;

    ScrollView scroll;
    LinearLayout root;
    LinearLayout cardsBox;
    TextView syncNote;
    JSONObject data;
    boolean syncing = false;
    boolean checkingUpdate = false;
    final Set<String> animatedRings = new HashSet<>();
    String screen = "home"; // home | settings
    String lastScreen = "";
    int homeScrollY = 0;
    String query = "";
    String lastSyncError = null;

    SharedPreferences prefs() { return getSharedPreferences(PREFS, MODE_PRIVATE); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        data = loadLocal();
        if (getIntent() != null && getIntent().getBooleanExtra("open_update", false)) {
            screen = "home";
            prefs().edit().remove("upd_prompted_code").apply();
        }
        render();
        sync(false);
        Updater.schedule(this);
        maybeRequestNotificationPermission();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Toda vez que o aplicativo volta para a tela, ele mesmo procura
        // atualização e pergunta na tela se quer atualizar.
        checkUpdateAuto();
    }

    boolean updatePromptShown = false;

    void checkUpdateAuto() {
        if (!Updater.autoEnabled(this)) return;
        long last = prefs().getLong(Updater.K_LAST_CHECK, 0);
        if (System.currentTimeMillis() - last < 5L * 60 * 1000) {
            maybePromptUpdate();
            return;
        }
        Updater.checkAsync(this, false, (available, message) -> {
            if (available) {
                render();
                maybePromptUpdate();
            }
        });
    }

    void maybePromptUpdate() {
        if (!Updater.updateAvailable(this) || updatePromptShown || isFinishing()) return;
        int avail = prefs().getInt(Updater.K_AVAIL_CODE, 0);
        int promptedCode = prefs().getInt("upd_prompted_code", 0);
        long promptedAt = prefs().getLong("upd_prompted_at", 0);
        // Pergunta uma vez por versão; se ele adiar, só pergunta de novo no dia seguinte.
        if (promptedCode >= avail &&
                System.currentTimeMillis() - promptedAt < 20L * 60 * 60 * 1000) return;
        updatePromptShown = true;
        prefs().edit().putInt("upd_prompted_code", avail)
                .putLong("upd_prompted_at", System.currentTimeMillis()).apply();
        String name = prefs().getString(Updater.K_AVAIL_NAME, "");
        String notes = prefs().getString(Updater.K_AVAIL_NOTES, "");
        long sizeBytes = prefs().getLong(Updater.K_AVAIL_SIZE, 0);
        String sizeTxt = sizeBytes > 0
                ? "\nDownload de cerca de " + Math.max(1, Math.round(sizeBytes / 1024f)) + " KB."
                : "";
        String body = "A versão " + name + " do Radar das Ofertas está disponível." + sizeTxt +
                (notes.isEmpty() ? "" : "\n\n" + notes) +
                "\n\nDeseja atualizar agora? Seus dados, favoritas e personalização continuam salvos.";
        new AlertDialog.Builder(this)
                .setTitle("Nova versão disponível")
                .setMessage(body)
                .setCancelable(true)
                .setNegativeButton("Agora não", (d, w) -> updatePromptShown = false)
                .setPositiveButton("Atualizar agora", (d, w) -> {
                    updatePromptShown = false;
                    startUpdate();
                })
                .setOnDismissListener(d -> updatePromptShown = false)
                .show();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra("open_update", false)) {
            screen = "home";
            prefs().edit().remove("upd_prompted_code").apply();
            render();
            maybePromptUpdate();
        }
    }

    @Override
    public void onBackPressed() {
        if ("settings".equals(screen)) {
            screen = "home";
            render();
        } else {
            super.onBackPressed();
        }
    }

    void maybeRequestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && Updater.notifyEnabled(this)
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 5);
        }
    }


    // ---------- paleta e escala ----------

    void computePalette() {
        String theme = prefs().getString(P_THEME, "escuro");
        if ("sistema".equals(theme)) {
            int night = getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK;
            dark = night == Configuration.UI_MODE_NIGHT_YES;
        } else {
            dark = !"claro".equals(theme);
        }
        int accentIdx = Math.max(0, Math.min(ACCENTS.length - 1, prefs().getInt(P_ACCENT, 0)));
        cAccent = ACCENTS[accentIdx];
        if (dark) {
            cBg = Color.parseColor("#0B0B10");
            cSurface = Color.parseColor("#15151D");
            cSurface2 = Color.parseColor("#1D1D28");
            cLine = Color.parseColor("#262634");
            cText = Color.parseColor("#F4F4F8");
            cMuted = Color.parseColor("#A6A6B6");
            cFaint = Color.parseColor("#8B8BA3");
        } else {
            cBg = Color.parseColor("#F4F4F7");
            cSurface = Color.parseColor("#FFFFFF");
            cSurface2 = Color.parseColor("#ECECF1");
            cLine = Color.parseColor("#E1E1EA");
            cText = Color.parseColor("#14141B");
            cMuted = Color.parseColor("#5C5C6E");
            cFaint = Color.parseColor("#6E6E7A");
        }
    }

    float textScale() {
        switch (prefs().getInt(P_TEXT, 1)) {
            case 0: return 0.92f;
            case 2: return 1.12f;
            case 3: return 1.25f;
            default: return 1.0f;
        }
    }

    boolean compact() { return prefs().getInt(P_DENSITY, 0) == 1; }
    int cornerRadius() { return prefs().getInt(P_CORNERS, 0) == 1 ? 8 : 18; }
    boolean anim() { return prefs().getBoolean(P_ANIM, true); }

    int soft(int color) {
        return Color.argb(dark ? 34 : 26, Color.red(color), Color.green(color), Color.blue(color));
    }

    // ---------- dados ----------

    JSONObject loadLocal() {
        String cached = prefs().getString(KEY_CACHE, null);
        if (cached != null) {
            try { return new JSONObject(cached); } catch (Exception ignored) {}
        }
        try (InputStream in = getAssets().open("radar.json")) {
            return new JSONObject(readAll(in));
        } catch (Exception e) {
            return new JSONObject();
        }
    }

    static String readAll(InputStream in) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    void sync(boolean manual) {
        if (syncing) return;
        syncing = true;
        if (manual) toast("Sincronizando dados…");
        new Thread(() -> {
            String error = null;
            JSONObject fresh = null;
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(SYNC_URL).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("Cache-Control", "no-cache");
                int code = conn.getResponseCode();
                if (code == 200) {
                    String body = readAll(conn.getInputStream());
                    JSONObject parsed = new JSONObject(body);
                    if (parsed.has("ofertas")) {
                        fresh = parsed;
                        prefs().edit().putString(KEY_CACHE, body)
                                .putLong(P_LAST_SYNC, System.currentTimeMillis()).apply();
                    } else {
                        error = "Dados recebidos incompletos — mantive os anteriores.";
                    }
                } else {
                    error = "Sincronização ainda não disponível — mostrando os dados salvos.";
                }
                conn.disconnect();
            } catch (Exception e) {
                error = "Sem conexão — mostrando o último dado salvo.";
            }
            final JSONObject result = fresh;
            final String err = error;
            final int oldDia = data.optInt("diaAtual", 0);
            final boolean hadCache = prefs().contains(KEY_CACHE);
            runOnUiThread(() -> {
                syncing = false;
                if (result != null) {
                    data = result;
                    if (hadCache && result.optInt("diaAtual", 0) > oldDia) {
                        notifyNewDay(result.optInt("diaAtual", 0));
                    }
                }
                lastSyncError = err;
                if (manual && err == null) toast("Dados atualizados.");
                render();
            });
        }).start();
    }

    void notifyNewDay(int dia) {
        try {
            android.app.NotificationManager nm =
                    (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        "dados_silenciosos", "Dados do monitoramento",
                        android.app.NotificationManager.IMPORTANCE_LOW);
                ch.setSound(null, null);
                ch.enableVibration(false);
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(this, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(
                    this, 77, open,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT |
                            android.app.PendingIntent.FLAG_IMMUTABLE);
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(this, "dados_silenciosos")
                    : new android.app.Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("Radar das Ofertas")
                    .setContentText("Chegaram os dados do dia " + dia + " do monitoramento.")
                    .setContentIntent(pi)
                    .setAutoCancel(true);
            if (Build.VERSION.SDK_INT < 33 ||
                    checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                nm.notify(77, b.build());
            }
        } catch (Exception ignored) {
        }
    }

    // ---------- render principal ----------

    void render() {
        computePalette();
        int y = scroll.getScrollY();
        scroll.setBackgroundColor(cBg);
        getWindow().setStatusBarColor(cBg);
        getWindow().setNavigationBarColor(cBg);
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = getWindow().getDecorView().getSystemUiVisibility();
            if (dark) flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
        }
        root.removeAllViews();
        root.setPadding(dp(16), dp(18), dp(16), dp(32));
        boolean screenChanged = !screen.equals(lastScreen);
        lastScreen = screen;
        if ("settings".equals(screen)) renderSettings();
        else renderHome();
        scroll.post(() -> scroll.scrollTo(0, y));
        if (anim() && screenChanged) {
            root.setAlpha(0f);
            root.setTranslationY(dp(14));
            root.animate().alpha(1f).translationY(0f).setDuration(260)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator())
                    .start();
        } else {
            root.setAlpha(1f);
            root.setTranslationY(0f);
        }
    }

    void renderHome() {
        JSONArray ofertas = data.optJSONArray("ofertas");
        if (ofertas == null) ofertas = new JSONArray();
        int diaAtual = data.optInt("diaAtual", 0);
        int totalDias = data.optInt("totalDias", 5);

        View strip = new View(this);
        strip.setBackground(round(cAccent, Color.TRANSPARENT, 999));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3));
        stripLp.setMargins(0, 0, 0, dp(16));
        strip.setLayoutParams(stripLp);
        root.addView(strip);

        // Cabeçalho: marca + título | atualizar dados + engrenagem
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(new RadarMark(this, cAccent, cText),
                new LinearLayout.LayoutParams(dp(38), dp(38)));
        LinearLayout titleBox = col();
        titleBox.setPadding(dp(12), 0, 0, 0);
        titleBox.addView(text("Radar das Ofertas", 19, cText, true));
        titleBox.addView(text("Monitoramento de continuidade", 12.5f, cMuted, false));
        header.addView(titleBox, weight(1));
        header.addView(iconButton(IconView.REFRESH, "Atualizar dados", v -> sync(true)));
        header.addView(gearButton());
        root.addView(header);

        // Banner de nova versão
        if (Updater.updateAvailable(this)) {
            root.addView(updateBanner());
        }

        // Cartão de progresso
        root.addView(progressCard(diaAtual, totalDias));

        if (lastSyncError != null) {
            LinearLayout errRow = row();
            errRow.setGravity(Gravity.CENTER_VERTICAL);
            errRow.setPadding(dp(2), dp(10), 0, 0);
            TextView note = text(lastSyncError, 12, AMBER, false);
            note.setLineSpacing(0, 1.25f);
            syncNote = note;
            errRow.addView(note, weight(1));
            TextView retry = text("Tentar de novo", 12.5f, cAccent, true);
            retry.setPadding(dp(12), dp(8), dp(2), dp(8));
            retry.setOnClickListener(v -> sync(true));
            errRow.addView(retry);
            root.addView(errRow);
        }

        // Resumo do dia
        String resumo = data.optString("resumoDoDia", "");
        if (prefs().getBoolean(P_SUMMARY, true) && !resumo.isEmpty()) {
            LinearLayout box = cardBox();
            box.setPadding(dp(16), dp(14), dp(16), dp(14));
            TextView label = text("RESUMO DO DIA", 10.5f, cAccent, true);
            box.addView(label);
            TextView r = text(resumo, 14, cText, false);
            r.setLineSpacing(0, 1.3f);
            r.setPadding(0, dp(6), 0, 0);
            box.addView(r);
            root.addView(box);
        }

        // Estatísticas rápidas
        root.addView(statsRow(ofertas));

        // Melhor oferta agora, um toque abre os detalhes dela
        JSONObject best = null;
        for (int i = 0; i < ofertas.length(); i++) {
            JSONObject o = ofertas.optJSONObject(i);
            if (o != null && (best == null ||
                    o.optInt("nota", 0) > best.optInt("nota", 0))) best = o;
        }
        if (best != null) {
            final JSONObject bestOffer = best;
            LinearLayout bestBox = col();
            bestBox.setBackground(round(soft(cAccent), cAccent, cornerRadius()));
            bestBox.setPadding(dp(16), dp(12), dp(16), dp(12));
            LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp2.setMargins(0, dp(12), 0, 0);
            bestBox.setLayoutParams(blp2);
            bestBox.addView(text("MELHOR OFERTA AGORA", 10.5f, cAccent, true));
            TextView bn = text(bestOffer.optString("nome", "") + "  ·  nota " +
                    bestOffer.optInt("nota", 0) + "  ·  " +
                    bestOffer.optInt("anunciosProduto", 0) + " anúncios", 14.5f, cText, true);
            bn.setPadding(0, dp(4), 0, 0);
            bn.setLineSpacing(0, 1.25f);
            bestBox.addView(bn);
            bestBox.setOnClickListener(v -> {
                Set<String> set = new HashSet<>(
                        prefs().getStringSet(P_EXPANDED, new HashSet<>()));
                set.add(offerId(bestOffer));
                prefs().edit().putStringSet(P_EXPANDED, set)
                        .putString(P_SORT, "nota").putString(P_STATUS, "todos")
                        .putInt("nota_min", 0).putBoolean(P_FAV_ONLY, false).apply();
                query = "";
                render();
                scroll.post(() -> scroll.smoothScrollTo(0, Math.max(0, cardsBox.getTop() - dp(8))));
            });
            ripple(bestBox);
            root.addView(bestBox);
        }

        // Busca
        root.addView(searchBox());

        // Ordenação + favoritas
        root.addView(sortRow());

        // Cards
        cardsBox = col();
        root.addView(cardsBox);
        renderCards();

        // Veredito
        String veredito = data.optString("veredito", "");
        if (!veredito.isEmpty()) {
            root.addView(sectionTitle("Veredito de continuidade"));
            LinearLayout box = cardBox();
            box.setPadding(dp(16), dp(14), dp(16), dp(14));
            TextView v = text(veredito, 14, cText, false);
            v.setLineSpacing(0, 1.3f);
            box.addView(v);
            root.addView(box);
        }

        // Diário
        JSONArray diario = data.optJSONArray("diario");
        if (prefs().getBoolean(P_DIARY, true) && diario != null && diario.length() > 0) {
            root.addView(sectionTitle("Diário do monitoramento"));
            LinearLayout box = cardBox();
            box.setPadding(dp(16), dp(8), dp(16), dp(8));
            for (int i = diario.length() - 1; i >= 0; i--) {
                JSONObject d = diario.optJSONObject(i);
                if (d == null) continue;
                LinearLayout item = col();
                item.setPadding(0, dp(8), 0, dp(8));
                item.addView(text("Dia " + d.optInt("dia", 0) + " · " +
                        fmtDate(d.optString("data", "")), 12, cAccent, true));
                TextView s = text(d.optString("resumo", ""), 13, cMuted, false);
                s.setLineSpacing(0, 1.3f);
                s.setPadding(0, dp(3), 0, 0);
                item.addView(s);
                box.addView(item);
                if (i > 0) box.addView(divider());
            }
            root.addView(box);
        }

        // Rodapé
        TextView footer = text("Versão " + Updater.currentVersionName(this) +
                " · Toque para verificar atualização", 12, cFaint, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(26), 0, 0);
        footer.setOnClickListener(v -> checkUpdateManual());
        root.addView(footer);
    }

    View gearButton() {
        FrameLayout frame = new FrameLayout(this);
        View btn = iconButton(IconView.GEAR, "Configurações", v -> {
            homeScrollY = scroll.getScrollY();
            screen = "settings";
            scroll.scrollTo(0, 0);
            render();
            scroll.post(() -> scroll.scrollTo(0, 0));
        });
        frame.addView(btn);
        if (Updater.updateAvailable(this)) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(RED_SOFT);
            g.setStroke(dp(2), cBg);
            dot.setBackground(g);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(12), dp(12));
            lp.gravity = Gravity.TOP | Gravity.END;
            lp.setMargins(0, dp(2), dp(2), 0);
            frame.addView(dot, lp);
        }
        return frame;
    }

    View iconButton(int kind, String description, View.OnClickListener listener) {
        FrameLayout frame = new FrameLayout(this);
        frame.setContentDescription(description);
        frame.setBackground(round(cSurface, cLine, 999));
        IconView icon = new IconView(this, kind, cText);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(22), dp(22));
        lp.gravity = Gravity.CENTER;
        frame.addView(icon, lp);
        frame.setOnClickListener(listener);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(dp(48), dp(48));
        flp.setMargins(dp(8), 0, 0, 0);
        frame.setLayoutParams(flp);
        return frame;
    }

    View updateBanner() {
        LinearLayout box = col();
        box.setBackground(round(soft(cAccent), cAccent, cornerRadius()));
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(16), 0, 0);
        box.setLayoutParams(lp);
        String name = prefs().getString(Updater.K_AVAIL_NAME, "");
        box.addView(text("Nova versão " + name + " disponível", 15, cText, true));
        String notes = prefs().getString(Updater.K_AVAIL_NOTES, "");
        if (!notes.isEmpty()) {
            TextView n = text(notes, 13, cMuted, false);
            n.setLineSpacing(0, 1.3f);
            n.setPadding(0, dp(6), 0, 0);
            box.addView(n);
        }
        Button update = primaryButton("Atualizar agora");
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(0, dp(12), 0, 0);
        box.addView(update, blp);
        update.setOnClickListener(v -> startUpdate());
        return box;
    }

    View progressCard(int diaAtual, int totalDias) {
        LinearLayout box = cardBox();
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(text("Dia " + diaAtual + " de " + totalDias, 15, cText, true), weight(1));
        String periodo = data.optString("periodo", "");
        if (!periodo.isEmpty()) top.addView(text(periodo, 12, cMuted, false));
        box.addView(top);

        // Barra de progresso
        FrameLayout track = new FrameLayout(this);
        track.setBackground(round(cSurface2, Color.TRANSPARENT, 999));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        tlp.setMargins(0, dp(12), 0, 0);
        track.setLayoutParams(tlp);
        View fill = new View(this);
        fill.setBackground(round(cAccent, Color.TRANSPARENT, 999));
        track.addView(fill);
        final float fraction = totalDias == 0 ? 0 : Math.min(1f, diaAtual / (float) totalDias);
        track.post(() -> {
            int target = Math.max(dp(8), Math.round(track.getWidth() * fraction));
            if (anim() && fraction > 0) {
                ValueAnimator va = ValueAnimator.ofInt(dp(8), target);
                va.setDuration(650);
                va.setInterpolator(new android.view.animation.DecelerateInterpolator());
                va.addUpdateListener(a -> fill.setLayoutParams(
                        new FrameLayout.LayoutParams((int) a.getAnimatedValue(), dp(8))));
                va.start();
            } else {
                fill.setLayoutParams(new FrameLayout.LayoutParams(target, dp(8)));
            }
        });
        box.addView(track);

        LinearLayout dots = row();
        dots.setGravity(Gravity.CENTER_VERTICAL);
        dots.setPadding(0, dp(10), 0, 0);
        for (int i = 0; i <= totalDias; i++) {
            View dot = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(i <= diaAtual ? cAccent : cSurface2);
            if (i > diaAtual) g.setStroke(dp(1), cLine);
            dot.setBackground(g);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
            dlp.setMargins(0, 0, dp(8), 0);
            dots.addView(dot, dlp);
            if (i < totalDias) {
                TextView dayLbl = text(String.valueOf(i), 10.5f,
                        i == diaAtual ? cAccent : cFaint, i == diaAtual);
                dayLbl.setPadding(0, 0, dp(10), 0);
                dots.addView(dayLbl);
            }
        }
        TextView lastLbl = text(String.valueOf(totalDias), 10.5f,
                diaAtual >= totalDias ? cAccent : cFaint, diaAtual >= totalDias);
        dots.addView(lastLbl);
        box.addView(dots);

        String proxima = data.optString("proximaConferencia", "");
        long lastSync = prefs().getLong(P_LAST_SYNC, 0);
        String sub;
        if (diaAtual >= totalDias) sub = "Monitoramento concluído.";
        else if (!proxima.isEmpty()) sub = "Próxima conferência: " + proxima;
        else sub = "";
        if (lastSync > 0) {
            if (!sub.isEmpty()) sub += "  ·  ";
            sub += "Dados de " + fmtAge(lastSync) + " (" + fmtTime(lastSync) + ")";
        }
        if (!sub.isEmpty()) {
            TextView s = text(sub, 12, cMuted, false);
            s.setPadding(0, dp(10), 0, 0);
            box.addView(s);
        }
        return box;
    }

    View statsRow(JSONArray ofertas) {
        int totalAnuncios = 0, escalando = 0, somaNotas = 0;
        for (int i = 0; i < ofertas.length(); i++) {
            JSONObject o = ofertas.optJSONObject(i);
            if (o == null) continue;
            totalAnuncios += o.optInt("anunciosProduto", 0);
            somaNotas += o.optInt("nota", 0);
            if ("escalando".equalsIgnoreCase(o.optString("status", ""))) escalando++;
        }
        int media = ofertas.length() == 0 ? 0 : Math.round(somaNotas / (float) ofertas.length());
        LinearLayout rowLayout = row();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        rowLayout.setLayoutParams(lp);
        rowLayout.addView(statBox(String.valueOf(ofertas.length()), "ofertas"), weight(1));
        rowLayout.addView(statDivider());
        rowLayout.addView(statBox(String.valueOf(totalAnuncios), "anúncios"), weight(1));
        rowLayout.addView(statDivider());
        rowLayout.addView(statBox(String.valueOf(media), "nota média"), weight(1));
        rowLayout.addView(statDivider());
        rowLayout.addView(statBox(String.valueOf(escalando), "escalando"), weight(1));
        return rowLayout;
    }

    View statBox(String value, String label) {
        LinearLayout box = col();
        box.setGravity(Gravity.CENTER);
        box.setBackground(round(cSurface, cLine, cornerRadius()));
        box.setPadding(dp(4), dp(12), dp(4), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(4), 0, dp(4), 0);
        box.setLayoutParams(lp);
        TextView v = text(value, 21, cText, true);
        v.setGravity(Gravity.CENTER);
        box.addView(v);
        TextView l = text(label.toUpperCase(Locale.forLanguageTag("pt-BR")), 9.5f, cFaint, true);
        l.setGravity(Gravity.CENTER);
        box.addView(l);
        return box;
    }

    View statDivider() {
        View d = new View(this);
        d.setBackgroundColor(cLine);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(1), dp(34));
        lp.gravity = Gravity.CENTER_VERTICAL;
        d.setLayoutParams(lp);
        return d;
    }

    View searchBox() {
        FrameLayout wrap = new FrameLayout(this);
        EditText search = new EditText(this);
        search.setHint("Buscar oferta ou anunciante…");
        search.setHintTextColor(cFaint);
        search.setTextColor(cText);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * textScale());
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setBackground(round(cSurface, cLine, 999));
        search.setPadding(dp(18), dp(12), dp(48), dp(12));
        search.setText(query);
        search.setSelection(query.length());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(14), 0, 0);
        wrap.setLayoutParams(lp);
        wrap.addView(search, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView clear = text("✕", 15, cMuted, true);
        clear.setGravity(Gravity.CENTER);
        clear.setContentDescription("Limpar busca");
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(dp(44), dp(44));
        clp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        clear.setLayoutParams(clp);
        clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        clear.setOnClickListener(v -> {
            query = "";
            search.setText("");
            clear.setVisibility(View.GONE);
            renderCards();
            search.requestFocus();
        });
        wrap.addView(clear);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                renderCards();
            }
        });
        return wrap;
    }

    View sortRow() {
        LinearLayout wrap = col();
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        wrap.setLayoutParams(lp);
        String sort = prefs().getString(P_SORT, "nota");
        LinearLayout seg = segmented(
                new String[]{"Nota", "Anúncios", "Variação", "Preço"},
                "nota".equals(sort) ? 0 : "anuncios".equals(sort) ? 1 :
                        "variacao".equals(sort) ? 2 : 3,
                idx -> {
                    prefs().edit().putString(P_SORT,
                            idx == 0 ? "nota" : idx == 1 ? "anuncios" :
                                    idx == 2 ? "variacao" : "preco").apply();
                    render();
                });
        wrap.addView(seg);
        boolean favOnly = prefs().getBoolean(P_FAV_ONLY, false);
        TextView fav = text((favOnly ? "★ " : "☆ ") + "Só favoritas", 13,
                favOnly ? Color.WHITE : cMuted, true);
        fav.setGravity(Gravity.CENTER);
        fav.setBackground(round(favOnly ? cAccent : cSurface, favOnly ? cAccent : cLine, 999));
        fav.setPadding(dp(16), dp(9), dp(16), dp(9));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.setMargins(0, dp(10), 0, 0);
        fav.setLayoutParams(flp);
        fav.setOnClickListener(v -> {
            prefs().edit().putBoolean(P_FAV_ONLY, !favOnly).apply();
            render();
        });
        wrap.addView(fav);

        String statusFilter = prefs().getString(P_STATUS, "todos");
        String[][] statuses = {{"todos", "Todos"}, {"escalando", "Escalando"},
                {"estavel", "Estável"}, {"caindo", "Caindo"}, {"zerou", "Zerou"},
                {"base", "Base"}};
        LinearLayout chipsWrap = col();
        LinearLayout chips = row();
        chips.setPadding(0, dp(10), 0, 0);
        chipsWrap.addView(chips);
        LinearLayout chips2 = row();
        chips2.setPadding(0, dp(8), 0, dp(2));
        chipsWrap.addView(chips2);
        int chipIndex = 0;
        for (String[] st : statuses) {
            boolean selected = st[0].equals(statusFilter);
            TextView chip = text((selected ? "✓ " : "") + st[1], 13, selected ? Color.WHITE : cMuted, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(round(selected ? cAccent : cSurface,
                    selected ? cAccent : cLine, 999));
            chip.setPadding(dp(16), dp(9), dp(16), dp(9));
            LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chlp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(chlp);
            chip.setOnClickListener(v -> {
                prefs().edit().putString(P_STATUS, st[0]).apply();
                render();
            });
            ripple(chip);
            if (chipIndex < 3) chips.addView(chip); else chips2.addView(chip);
            chipIndex++;
        }
        wrap.addView(chipsWrap);

        int notaMin = prefs().getInt("nota_min", 0);
        LinearLayout notaRow = row();
        notaRow.setGravity(Gravity.CENTER_VERTICAL);
        notaRow.setPadding(0, dp(10), 0, 0);
        TextView notaLbl = text("Nota mínima", 12.5f, cMuted, true);
        notaLbl.setPadding(0, 0, dp(10), 0);
        notaRow.addView(notaLbl);
        int[] mins = {0, 70, 80, 85};
        String[] minLabels = {"Todas", "70+", "80+", "85+"};
        for (int i = 0; i < mins.length; i++) {
            final int min = mins[i];
            boolean sel = notaMin == min;
            TextView chip = text((sel ? "✓ " : "") + minLabels[i], 13,
                    sel ? Color.WHITE : cMuted, true);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(round(sel ? cAccent : cSurface, sel ? cAccent : cLine, 999));
            chip.setPadding(dp(14), dp(8), dp(14), dp(8));
            LinearLayout.LayoutParams chlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            chlp.setMargins(0, 0, dp(8), 0);
            chip.setLayoutParams(chlp);
            chip.setOnClickListener(v -> {
                prefs().edit().putInt("nota_min", min).apply();
                render();
            });
            ripple(chip);
            notaRow.addView(chip);
        }
        wrap.addView(notaRow);
        return wrap;
    }

    // ---------- cards das ofertas ----------

    List<JSONObject> sortedOffers() {
        JSONArray ofertas = data.optJSONArray("ofertas");
        List<JSONObject> list = new ArrayList<>();
        if (ofertas != null) {
            for (int i = 0; i < ofertas.length(); i++) {
                JSONObject o = ofertas.optJSONObject(i);
                if (o != null) list.add(o);
            }
        }
        String sort = prefs().getString(P_SORT, "nota");
        Collections.sort(list, (a, b) -> {
            int loteCmp = b.optString("lote", "2026-12-25")
                    .compareTo(a.optString("lote", "2026-12-25"));
            if (loteCmp != 0) return loteCmp;
            if ("anuncios".equals(sort)) {
                return Integer.compare(b.optInt("anunciosProduto", 0),
                        a.optInt("anunciosProduto", 0));
            }
            if ("variacao".equals(sort)) {
                return Integer.compare(variation(b), variation(a));
            }
            if ("preco".equals(sort)) {
                return Double.compare(priceValue(a), priceValue(b));
            }
            return Integer.compare(b.optInt("nota", 0), a.optInt("nota", 0));
        });
        return list;
    }

    static double priceValue(JSONObject o) {
        String raw = o.optString("precoEntrada", "")
                .replaceAll("[^0-9,.]", "").replace(".", "").replace(",", ".");
        try {
            return raw.isEmpty() ? Double.MAX_VALUE : Double.parseDouble(raw);
        } catch (Exception e) {
            return Double.MAX_VALUE;
        }
    }

    static int variation(JSONObject o) {
        JSONArray snaps = o.optJSONArray("snapshots");
        if (snaps == null || snaps.length() < 2) return 0;
        int first = snaps.optJSONObject(0).optInt("anuncios", 0);
        int last = snaps.optJSONObject(snaps.length() - 1).optInt("anuncios", 0);
        return last - first;
    }

    void renderCards() {
        if (cardsBox == null) return;
        cardsBox.removeAllViews();
        Set<String> favs = prefs().getStringSet(P_FAVS, new HashSet<>());
        boolean favOnly = prefs().getBoolean(P_FAV_ONLY, false);
        String statusFilter = prefs().getString(P_STATUS, "todos");
        String q = query.trim().toLowerCase(Locale.forLanguageTag("pt-BR"));
        List<JSONObject> list = sortedOffers();
        int shown = 0;
        String lastLote = null;
        for (int i = 0; i < list.size(); i++) {
            JSONObject o = list.get(i);
            String id = offerId(o);
            if (favOnly && !favs.contains(id)) continue;
            if (o.optInt("nota", 0) < prefs().getInt("nota_min", 0)) continue;
            if (!"todos".equals(statusFilter)) {
                String st = o.optString("status", "base")
                        .toLowerCase(Locale.forLanguageTag("pt-BR")).replace("á", "a");
                if (!st.equals(statusFilter)) continue;
            }
            if (!q.isEmpty()) {
                String hay = (o.optString("nome", "") + " " + o.optString("detalhe", "") +
                        " " + o.optString("checkout", "") + " " + o.optString("riscos", "") +
                        " " + String.valueOf(o.optJSONArray("modelagens")))
                        .toLowerCase(Locale.forLanguageTag("pt-BR"));
                if (!hay.contains(q)) continue;
            }
            String lote = o.optString("lote", "2026-12-25");
            if (!lote.equals(lastLote)) {
                lastLote = lote;
                String[] parts = lote.split("-");
                String label = parts.length == 3
                        ? "LOTE DE " + parts[2] + "/" + parts[1] + "/" + parts[0]
                        : "LOTE " + lote;
                TextView header = text(label, 12, cAccent, true);
                header.setPadding(dp(2), dp(18), 0, dp(2));
                cardsBox.addView(header);
            }
            cardsBox.addView(card(shown + 1, o, favs.contains(id)));
            shown++;
        }
        LinearLayout countRow = row();
        countRow.setGravity(Gravity.CENTER_VERTICAL);
        countRow.setPadding(dp(2), dp(16), 0, 0);
        TextView count = text(shown == 1 ? "1 oferta" : shown + " ofertas",
                12, cFaint, true);
        countRow.addView(count, weight(1));
        boolean anyOpen = !prefs().getStringSet(P_EXPANDED, new HashSet<>()).isEmpty();
        TextView expandAll = text(anyOpen ? "Recolher todas" : "Expandir todas",
                12.5f, cAccent, true);
        expandAll.setPadding(dp(10), dp(6), dp(2), dp(6));
        expandAll.setOnClickListener(v -> {
            if (anyOpen) {
                prefs().edit().putStringSet(P_EXPANDED, new HashSet<>()).apply();
            } else {
                Set<String> all = new HashSet<>();
                for (JSONObject o : sortedOffers()) all.add(offerId(o));
                prefs().edit().putStringSet(P_EXPANDED, all).apply();
            }
            renderCards();
        });
        countRow.addView(expandAll);
        cardsBox.addView(countRow, 0);

        Set<String> compare = prefs().getStringSet("compare_ids", new HashSet<>());
        if (compare.size() == 2) {
            List<JSONObject> pair = new ArrayList<>();
            for (JSONObject o : sortedOffers())
                if (compare.contains(offerId(o))) pair.add(o);
            if (pair.size() == 2) {
                Button cmp = primaryButton("Comparar as duas ofertas selecionadas");
                LinearLayout.LayoutParams cmpLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                cmpLp.setMargins(0, dp(10), 0, 0);
                cmp.setLayoutParams(cmpLp);
                cmp.setOnClickListener(v -> showCompare(pair.get(0), pair.get(1)));
                cardsBox.addView(cmp, 1);
            }
        }
        if (shown == 0) {
            LinearLayout box = cardBox();
            box.setPadding(dp(16), dp(20), dp(16), dp(20));
            String emptyMsg;
            if (favOnly) emptyMsg = "Nenhuma favorita por aqui ainda. Toque na estrela de uma oferta para marcar.";
            else if (!q.isEmpty()) emptyMsg = "Nenhuma oferta encontrada para essa busca.";
            else emptyMsg = "Nenhuma oferta com esse status por enquanto. Assim que o monitoramento andar, elas aparecem aqui.";
            TextView symbol = text("◎", 34, cAccent, false);
            symbol.setGravity(Gravity.CENTER);
            box.addView(symbol);
            TextView t = text(emptyMsg, 14, cMuted, false);
            t.setGravity(Gravity.CENTER);
            t.setLineSpacing(0, 1.3f);
            t.setPadding(0, dp(10), 0, 0);
            box.addView(t);
            cardsBox.addView(box);
        }
    }

    static String offerId(JSONObject o) {
        String id = o.optString("id", "");
        return id.isEmpty() ? o.optString("nome", "") : id;
    }

    View card(int pos, JSONObject o, boolean favorite) {
        String id = offerId(o);
        Set<String> expanded = new HashSet<>(
                prefs().getStringSet(P_EXPANDED, new HashSet<>()));
        boolean open = expanded.contains(id);
        int pad = compact() ? 12 : 16;

        LinearLayout card = col();
        card.setBackground(round(cSurface, open ? cAccent : cLine, cornerRadius()));
        card.setElevation(dp(2));
        card.setPadding(dp(pad), dp(pad - 2), dp(pad), dp(pad - 2));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(compact() ? 8 : 12), 0, 0);
        card.setLayoutParams(clp);

        // Cabeçalho: posição, nome, estrela, nota
        LinearLayout head = row();
        head.setGravity(Gravity.TOP);
        TextView posTv = text(String.valueOf(pos), 12.5f, cMuted, true);
        posTv.setGravity(Gravity.CENTER);
        posTv.setBackground(round(cSurface2, cLine, 999));
        LinearLayout.LayoutParams posLp = new LinearLayout.LayoutParams(dp(30), dp(30));
        posLp.setMargins(0, dp(2), dp(10), 0);
        posTv.setLayoutParams(posLp);
        head.addView(posTv);
        LinearLayout nameBox = col();
        if (o.optInt("nota", 0) >= 88) {
            TextView badge = text("DESTAQUE", 9.5f, cAccent, true);
            badge.setPadding(0, 0, 0, dp(3));
            nameBox.addView(badge);
        }
        TextView nome = text(o.optString("nome", ""), 17, cText, true);
        nome.setLineSpacing(0, 1.15f);
        nameBox.addView(nome);
        String detalhe = o.optString("detalhe", "");
        if (!detalhe.isEmpty()) {
            TextView d = text(detalhe, 11.5f, cFaint, false);
            d.setPadding(0, dp(2), 0, 0);
            nameBox.addView(d);
        }
        head.addView(nameBox, weight(1));

        TextView star = text(favorite ? "★" : "☆", 20, favorite ? AMBER : cFaint, false);
        star.setGravity(Gravity.CENTER);
        star.setMinWidth(dp(48));
        star.setMinHeight(dp(48));
        star.setPadding(dp(8), dp(4), dp(8), dp(4));
        star.setContentDescription(favorite ? "Desfavoritar" : "Favoritar");
        star.setOnClickListener(v -> {
            if (anim()) {
                star.animate().scaleX(1.45f).scaleY(1.45f).setDuration(110)
                        .withEndAction(() -> {
                            star.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                            toggleFavorite(id);
                        }).start();
            } else {
                toggleFavorite(id);
            }
        });
        head.addView(star);

        LinearLayout notaBox = col();
        notaBox.setGravity(Gravity.CENTER);
        boolean ringAnim = anim() && animatedRings.add(id);
        int notaVal = o.optInt("nota", 0);
        int ringColor = notaVal >= 85 ? GREEN : notaVal >= 75 ? cAccent : AMBER;
        notaBox.addView(new NotaRing(this, notaVal, ringColor, cLine, cText, ringAnim),
                new LinearLayout.LayoutParams(dp(52), dp(52)));
        TextView notaLbl = text("nota", 9.5f, cMuted, false);
        notaLbl.setGravity(Gravity.CENTER);
        notaBox.addView(notaLbl);
        head.addView(notaBox);
        card.addView(head);

        // Métricas em grade: anúncios, vídeos e preço, cada um no seu espaço
        LinearLayout metrics = row();
        metrics.setGravity(Gravity.TOP);
        metrics.setPadding(dp(40), dp(14), 0, 0);
        metrics.addView(metric(String.valueOf(o.optInt("anunciosProduto", 0)), "anúncios"), weight(1f));
        metrics.addView(metric(String.valueOf(o.optInt("videos", 0)), "vídeos"), weight(1f));
        String preco = o.optString("precoEntrada", "").replace("R$", "").trim() + " → " +
                o.optString("precoCompleto", "").replace("R$", "").trim();
        metrics.addView(metric(preco, "R$ entrada → completo"), weight(1.6f));
        card.addView(metrics);

        LinearLayout statusRow = row();
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setPadding(dp(40), dp(12), 0, 0);
        statusRow.addView(statusPill(o.optString("status", "base")));
        String marca = prefs().getString("marca_" + id, "");
        if (!marca.isEmpty()) {
            TextView marcaPill = statusPillCustom("◆ " + marca, cAccent);
            LinearLayout.LayoutParams mplp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mplp.setMargins(dp(8), 0, 0, 0);
            marcaPill.setLayoutParams(mplp);
            statusRow.addView(marcaPill);
        }
        card.addView(statusRow);

        int diff = variation(o);
        JSONArray snaps = o.optJSONArray("snapshots");
        if (snaps != null && snaps.length() > 1 && diff != 0) {
            TextView v = text((diff > 0 ? "▲ +" : "▼ ") + diff + " anúncios desde o dia 0",
                    12, diff > 0 ? GREEN : RED_SOFT, true);
            v.setPadding(dp(40), dp(10), 0, 0);
            card.addView(v);
        }

        View.OnClickListener toggle = v -> {
            Set<String> set = new HashSet<>(prefs().getStringSet(P_EXPANDED, new HashSet<>()));
            if (set.contains(id)) set.remove(id); else set.add(id);
            prefs().edit().putStringSet(P_EXPANDED, set).apply();
            renderCards();
        };
        head.setOnClickListener(toggle);
        metrics.setOnClickListener(toggle);
        View.OnLongClickListener longFav = v -> {
            toggleFavorite(id);
            toast(prefs().getStringSet(P_FAVS, new HashSet<>()).contains(id)
                    ? "Favoritada." : "Removida das favoritas.");
            return true;
        };
        card.setOnLongClickListener(longFav);
        head.setOnLongClickListener(longFav);
        metrics.setOnLongClickListener(longFav);

        TextView hint = text(open ? "Toque para fechar  ⌃" : "Toque para detalhes  ⌄",
                11.5f, cFaint, false);
        hint.setPadding(dp(40), dp(12), 0, 0);
        hint.setOnClickListener(toggle);
        card.addView(hint);

        if (open) {
            LinearLayout detailBox = col();
            card.addView(detailBox);
            if (anim()) {
                detailBox.setAlpha(0f);
                detailBox.setTranslationY(dp(-6));
                detailBox.animate().alpha(1f).translationY(0f).setDuration(240)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator())
                        .start();
            }
            detailBox.addView(spacerView(12));
            detailBox.addView(divider());
            if (snaps != null && snaps.length() > 1) {
                List<Integer> values = new ArrayList<>();
                for (int i = 0; i < snaps.length(); i++)
                    values.add(snaps.optJSONObject(i).optInt("anuncios", 0));
                Sparkline spark = new Sparkline(this, values, cAccent, cMuted, cLine);
                LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(64));
                slp.setMargins(0, dp(12), 0, 0);
                detailBox.addView(spark, slp);
                TextView cap = text("Anúncios do produto por dia", 11, cFaint, false);
                cap.setPadding(0, dp(4), 0, 0);
                detailBox.addView(cap);
            }
            detail(detailBox, "Anúncios do anunciante", o.optString("anunciosAnunciante", ""));
            detail(detailBox, "Anúncio mais antigo", o.optString("maisAntigo", ""));
            detail(detailBox, "Checkout", o.optString("checkout", ""));
            JSONArray mods = o.optJSONArray("modelagens");
            if (mods != null && mods.length() > 0) {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < mods.length(); i++) {
                    if (i > 0) sb.append("\n");
                    sb.append("• ").append(mods.optString(i));
                }
                detail(detailBox, "Modelagens", sb.toString());
            }
            detail(detailBox, "Riscos", o.optString("riscos", ""));

            // Anotação pessoal
            TextView noteLabel = text("MINHA ANOTAÇÃO", 10.5f, cMuted, true);
            noteLabel.setPadding(0, dp(16), 0, dp(6));
            detailBox.addView(noteLabel);
            EditText note = new EditText(this);
            note.setHint("Escreva o que quiser lembrar desta oferta…");
            note.setHintTextColor(cFaint);
            note.setTextColor(cText);
            note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * textScale());
            note.setBackground(round(cSurface2, cLine, cornerRadius() - 4));
            note.setPadding(dp(14), dp(10), dp(14), dp(10));
            note.setMinLines(1);
            note.setMaxLines(4);
            note.setText(prefs().getString("note_" + id, ""));
            note.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) saveNote(id, note.getText().toString());
            });
            detailBox.addView(note);
            TextView save = text("Salvar anotação", 13, cAccent, true);
            save.setPadding(dp(2), dp(8), dp(2), 0);
            save.setOnClickListener(v -> {
                saveNote(id, note.getText().toString());
                toast("Anotação salva.");
                renderCards();
            });
            detailBox.addView(save);
            long noteTs = prefs().getLong("note_ts_" + id, 0);
            if (noteTs > 0 && !prefs().getString("note_" + id, "").isEmpty()) {
                TextView noteWhen = text("Editada em " + fmtDateTime(noteTs), 11, cFaint, false);
                noteWhen.setPadding(dp(2), dp(4), 0, 0);
                detailBox.addView(noteWhen);
            }

            // Ações
            LinearLayout btns = row();
            btns.setPadding(0, dp(16), 0, 0);
            Button bAds = primaryButton("Anúncios ↗");
            bAds.setOnClickListener(v -> openUrl(o.optString("biblioteca", "")));
            Button bPage = secondaryButton("Página de vendas ↗");
            bPage.setOnClickListener(v -> openUrl(o.optString("pagina", "")));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            blp.setMargins(0, 0, dp(8), 0);
            btns.addView(bAds, blp);
            btns.addView(bPage, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            detailBox.addView(btns);

            TextView marcaLabel = text("MINHA MARCA", 10.5f, cMuted, true);
            marcaLabel.setPadding(0, dp(18), 0, dp(8));
            detailBox.addView(marcaLabel);
            LinearLayout marcaRow = row();
            String[] marcas = {"", "Observando", "Testando", "Descartada"};
            String[] marcaLabels = {"Nenhuma", "Observando", "Testando", "Descartada"};
            String marcaAtual = prefs().getString("marca_" + id, "");
            for (int i = 0; i < marcas.length; i++) {
                final String m = marcas[i];
                boolean sel = m.equals(marcaAtual);
                TextView chip = text((sel ? "✓ " : "") + marcaLabels[i], 12,
                        sel ? Color.WHITE : cMuted, true);
                chip.setGravity(Gravity.CENTER);
                chip.setBackground(round(sel ? cAccent : cSurface2,
                        sel ? cAccent : cLine, 999));
                chip.setPadding(dp(10), dp(8), dp(10), dp(8));
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                mlp.setMargins(0, 0, i < marcas.length - 1 ? dp(6) : 0, 0);
                chip.setLayoutParams(mlp);
                chip.setOnClickListener(v -> {
                    if (m.isEmpty()) prefs().edit().remove("marca_" + id).apply();
                    else prefs().edit().putString("marca_" + id, m).apply();
                    renderCards();
                });
                ripple(chip);
                marcaRow.addView(chip);
            }
            detailBox.addView(marcaRow);

            LinearLayout actions = row();
            actions.setGravity(Gravity.CENTER);
            actions.setPadding(0, dp(16), 0, 0);
            boolean inCompare = prefs().getStringSet("compare_ids", new HashSet<>()).contains(id);
            TextView compareBtn = text(inCompare ? "✓ Na comparação" : "Comparar",
                    13, inCompare ? cAccent : cMuted, true);
            compareBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
            compareBtn.setOnClickListener(v -> toggleCompare(id));
            actions.addView(compareBtn);
            TextView copyBtn = text("Copiar links", 13, cMuted, true);
            copyBtn.setPadding(dp(12), dp(8), dp(12), dp(8));
            copyBtn.setOnClickListener(v -> copyLinks(o));
            actions.addView(copyBtn);
            TextView share = text("Compartilhar", 13, cMuted, true);
            share.setPadding(dp(12), dp(8), dp(12), dp(8));
            share.setOnClickListener(v -> shareOffer(o));
            actions.addView(share);
            detailBox.addView(actions);
        }
        return card;
    }

    void saveNote(String id, String value) {
        prefs().edit().putString("note_" + id, value.trim())
                .putLong("note_ts_" + id, System.currentTimeMillis()).apply();
    }

    void toggleFavorite(String id) {
        Set<String> favs = new HashSet<>(prefs().getStringSet(P_FAVS, new HashSet<>()));
        if (favs.contains(id)) favs.remove(id); else favs.add(id);
        prefs().edit().putStringSet(P_FAVS, favs).apply();
        renderCards();
    }

    View metric(String value, String label) {
        LinearLayout box = col();
        TextView v = text(value, 15, cText, true);
        v.setSingleLine(true);
        box.addView(v);
        TextView l = text(label, 10.5f, cFaint, false);
        box.addView(l);
        return box;
    }

    void detail(LinearLayout parent, String label, String value) {
        if (value == null || value.isEmpty()) return;
        TextView l = text(label.toUpperCase(Locale.forLanguageTag("pt-BR")), 10.5f, cMuted, true);
        l.setPadding(0, dp(14), 0, dp(3));
        parent.addView(l);
        TextView v = text(value, 14, cText, false);
        v.setLineSpacing(0, 1.3f);
        parent.addView(v);
    }

    TextView statusPill(String status) {
        String label;
        int color;
        switch (status == null ? "" : status.toLowerCase(Locale.forLanguageTag("pt-BR"))) {
            case "escalando": label = "Escalando"; color = GREEN; break;
            case "estável": case "estavel": label = "Estável"; color = BLUE; break;
            case "caindo": label = "Caindo"; color = AMBER; break;
            case "zerou": label = "Zerou"; color = RED_SOFT; break;
            default: label = "Base"; color = cMuted; break;
        }
        TextView t = text("● " + label, 11, color, true);
        t.setBackground(round(soft(color), Color.TRANSPARENT, 999));
        t.setPadding(dp(10), dp(5), dp(10), dp(5));
        return t;
    }

    void shareOffer(JSONObject o) {
        String text = o.optString("nome", "") + " — nota " + o.optInt("nota", 0) + "\n" +
                o.optInt("anunciosProduto", 0) + " anúncios · " + o.optInt("videos", 0) +
                " vídeos · " + o.optString("precoEntrada", "") + " → " +
                o.optString("precoCompleto", "") + "\n" +
                "Página: " + o.optString("pagina", "") + "\n" +
                "Anúncios: " + o.optString("biblioteca", "");
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        try {
            startActivity(Intent.createChooser(send, "Compartilhar oferta"));
        } catch (Exception e) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("oferta", text));
            toast("Resumo copiado.");
        }
    }

    void toggleCompare(String id) {
        Set<String> set = new HashSet<>(prefs().getStringSet("compare_ids", new HashSet<>()));
        if (set.contains(id)) {
            set.remove(id);
            toast("Removida da comparação.");
        } else if (set.size() >= 2) {
            toast("Já há duas ofertas na comparação. Tire uma para trocar.");
            return;
        } else {
            set.add(id);
            toast(set.size() == 2
                    ? "Duas selecionadas: toque em Comparar no topo da lista."
                    : "Selecionada. Escolha mais uma oferta para comparar.");
        }
        prefs().edit().putStringSet("compare_ids", set).apply();
        renderCards();
    }

    void showCompare(JSONObject a, JSONObject b) {
        StringBuilder sb = new StringBuilder();
        sb.append(a.optString("nome", "")).append("\n×\n")
                .append(b.optString("nome", "")).append("\n\n");
        String[][] rows = {
                {"Nota", String.valueOf(a.optInt("nota", 0)), String.valueOf(b.optInt("nota", 0))},
                {"Anúncios", String.valueOf(a.optInt("anunciosProduto", 0)),
                        String.valueOf(b.optInt("anunciosProduto", 0))},
                {"Vídeos", String.valueOf(a.optInt("videos", 0)),
                        String.valueOf(b.optInt("videos", 0))},
                {"Preço", a.optString("precoEntrada", "") + " → " + a.optString("precoCompleto", ""),
                        b.optString("precoEntrada", "") + " → " + b.optString("precoCompleto", "")},
                {"Status", a.optString("status", ""), b.optString("status", "")},
                {"Variação", String.valueOf(variation(a)), String.valueOf(variation(b))},
                {"Mais antigo", a.optString("maisAntigo", ""), b.optString("maisAntigo", "")},
                {"Checkout", a.optString("checkout", ""), b.optString("checkout", "")},
        };
        for (String[] r : rows) {
            sb.append(r[0]).append(":  ").append(r[1]).append("   ×   ").append(r[2]).append("\n");
        }
        new AlertDialog.Builder(this)
                .setTitle("Comparação")
                .setMessage(sb.toString().trim())
                .setNegativeButton("Limpar comparação", (d, w) -> {
                    prefs().edit().remove("compare_ids").apply();
                    renderCards();
                })
                .setPositiveButton("Fechar", null)
                .show();
    }

    void copyLinks(JSONObject o) {
        String text = o.optString("nome", "") + "\nPágina: " + o.optString("pagina", "") +
                "\nAnúncios: " + o.optString("biblioteca", "");
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("links", text));
        toast("Links copiados.");
    }

    void shareReport() {
        StringBuilder sb = new StringBuilder();
        sb.append("Radar das Ofertas — dia ").append(data.optInt("diaAtual", 0))
                .append(" de ").append(data.optInt("totalDias", 5)).append("\n");
        String resumo = data.optString("resumoDoDia", "");
        if (!resumo.isEmpty()) sb.append(resumo).append("\n");
        List<JSONObject> list = sortedOffers();
        for (int i = 0; i < list.size(); i++) {
            JSONObject o = list.get(i);
            sb.append("\n").append(i + 1).append(". ").append(o.optString("nome", ""))
                    .append(" — nota ").append(o.optInt("nota", 0))
                    .append(" · ").append(o.optInt("anunciosProduto", 0)).append(" anúncios")
                    .append(" · ").append(o.optInt("videos", 0)).append(" vídeos")
                    .append(" · ").append(o.optString("precoEntrada", ""))
                    .append(" → ").append(o.optString("precoCompleto", ""))
                    .append(" · ").append(o.optString("status", ""))
                    .append("\n").append(o.optString("pagina", ""));
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, sb.toString());
        try {
            startActivity(Intent.createChooser(send, "Compartilhar relatório"));
        } catch (Exception e) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("relatorio", sb.toString()));
            toast("Relatório copiado.");
        }
    }

    void openUrl(String url) {
        if (url == null || url.isEmpty()) {
            toast("Link ainda não disponível.");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("Não consegui abrir o link.");
        }
    }

    // ---------- configurações ----------

    void renderSettings() {
        LinearLayout header = row();
        header.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout back = new FrameLayout(this);
        back.setContentDescription("Voltar");
        back.setBackground(round(cSurface, cLine, 999));
        IconView backIcon = new IconView(this, IconView.BACK, cText);
        FrameLayout.LayoutParams bip = new FrameLayout.LayoutParams(dp(22), dp(22));
        bip.gravity = Gravity.CENTER;
        back.addView(backIcon, bip);
        back.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        back.setOnClickListener(v -> {
            screen = "home";
            render();
            scroll.post(() -> scroll.scrollTo(0, homeScrollY));
        });
        header.addView(back);
        LinearLayout titleBox = col();
        titleBox.setPadding(dp(14), 0, 0, 0);
        titleBox.addView(text("Configurações", 19, cText, true));
        titleBox.addView(text("Personalização, atualizações e dados", 12.5f, cMuted, false));
        header.addView(titleBox, weight(1));
        root.addView(header);

        // ----- Personalização -----
        root.addView(sectionTitle("Personalização"));
        LinearLayout pers = cardBox();
        pers.setPadding(dp(16), dp(16), dp(16), dp(16));

        pers.addView(settingLabel("Prévia"));
        pers.addView(previewCard());

        pers.addView(settingLabel("Tema"));
        String theme = prefs().getString(P_THEME, "escuro");
        pers.addView(segmented(new String[]{"Escuro", "Claro", "Sistema"},
                "escuro".equals(theme) ? 0 : "claro".equals(theme) ? 1 : 2,
                idx -> {
                    prefs().edit().putString(P_THEME,
                            idx == 0 ? "escuro" : idx == 1 ? "claro" : "sistema").apply();
                    render();
                }));

        pers.addView(settingLabel("Cor de destaque"));
        pers.addView(accentRow());

        pers.addView(settingLabel("Tamanho do texto"));
        pers.addView(segmented(new String[]{"Compacto", "Padrão", "Grande", "Maior"},
                prefs().getInt(P_TEXT, 1),
                idx -> {
                    prefs().edit().putInt(P_TEXT, idx).apply();
                    render();
                }));

        pers.addView(settingLabel("Densidade dos cartões"));
        pers.addView(segmented(new String[]{"Confortável", "Compacta"},
                prefs().getInt(P_DENSITY, 0),
                idx -> {
                    prefs().edit().putInt(P_DENSITY, idx).apply();
                    render();
                }));

        pers.addView(settingLabel("Cantos"));
        pers.addView(segmented(new String[]{"Arredondados", "Quadrados"},
                prefs().getInt(P_CORNERS, 0),
                idx -> {
                    prefs().edit().putInt(P_CORNERS, idx).apply();
                    render();
                }));

        pers.addView(dividerSpaced());
        pers.addView(toggleRow("Resumo do dia", "Mostra o resumo no topo da tela inicial",
                prefs().getBoolean(P_SUMMARY, true),
                on -> prefs().edit().putBoolean(P_SUMMARY, on).apply()));
        pers.addView(toggleRow("Diário do monitoramento", "Mostra o histórico dia a dia no fim da lista",
                prefs().getBoolean(P_DIARY, true),
                on -> prefs().edit().putBoolean(P_DIARY, on).apply()));
        pers.addView(toggleRow("Animações", "Transições suaves ao abrir e rolar",
                prefs().getBoolean(P_ANIM, true),
                on -> prefs().edit().putBoolean(P_ANIM, on).apply()));
        root.addView(pers);

        // ----- Atualizações -----
        root.addView(sectionTitle("Atualizações do aplicativo"));
        LinearLayout upd = cardBox();
        upd.setPadding(dp(16), dp(16), dp(16), dp(16));

        LinearLayout verRow = row();
        verRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout verBox = col();
        verBox.addView(text("Versão atual", 14, cText, true));
        verBox.addView(text(Updater.currentVersionName(this) + " (código " +
                Updater.currentVersionCode(this) + ")", 12.5f, cMuted, false));
        verRow.addView(verBox, weight(1));
        if (Updater.updateAvailable(this)) {
            verRow.addView(statusPillCustom(
                    "Nova: " + prefs().getString(Updater.K_AVAIL_NAME, ""), cAccent));
        } else {
            verRow.addView(statusPillCustom("Atualizado", GREEN));
        }
        upd.addView(verRow);

        long lastCheck = prefs().getLong(Updater.K_LAST_CHECK, 0);
        TextView last = text(lastCheck > 0
                ? "Última verificação: " + fmtDateTime(lastCheck)
                : "Ainda não verifiquei nesta versão.", 12.5f, cMuted, false);
        last.setPadding(0, dp(10), 0, 0);
        upd.addView(last);

        if (Updater.updateAvailable(this)) {
            String notes = prefs().getString(Updater.K_AVAIL_NOTES, "");
            if (!notes.isEmpty()) {
                TextView n = text(notes, 13, cMuted, false);
                n.setLineSpacing(0, 1.3f);
                n.setPadding(0, dp(10), 0, 0);
                upd.addView(n);
            }
            Button update = primaryButton("Atualizar para a versão " +
                    prefs().getString(Updater.K_AVAIL_NAME, ""));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(0, dp(14), 0, 0);
            upd.addView(update, blp);
            update.setOnClickListener(v -> startUpdate());
        }

        Button check = secondaryButton(checkingUpdate
                ? "Verificando…" : "Verificar atualização agora");
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, dp(10), 0, 0);
        upd.addView(check, clp);
        check.setOnClickListener(v -> checkUpdateManual());

        upd.addView(dividerSpaced());
        upd.addView(toggleRow("Verificar automaticamente",
                "Procura nova versão ao abrir e a cada 6 horas",
                Updater.autoEnabled(this), on -> {
                    prefs().edit().putBoolean(Updater.K_AUTO, on).apply();
                    Updater.schedule(this);
                }));
        upd.addView(toggleRow("Notificar nova versão",
                "Aviso no celular quando houver atualização",
                Updater.notifyEnabled(this), on -> {
                    prefs().edit().putBoolean(Updater.K_NOTIFY, on).apply();
                    if (on) maybeRequestNotificationPermission();
                }));

        if (Build.VERSION.SDK_INT >= 26 &&
                !getPackageManager().canRequestPackageInstalls()) {
            TextView warn = text("Para atualizar por aqui, falta permitir que o Radar " +
                    "instale as próprias atualizações (uma vez só).", 12.5f, AMBER, false);
            warn.setLineSpacing(0, 1.3f);
            warn.setPadding(0, dp(12), 0, 0);
            upd.addView(warn);
            Button allow = secondaryButton("Permitir instalação pelo aplicativo");
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.setMargins(0, dp(10), 0, 0);
            upd.addView(allow, alp);
            allow.setOnClickListener(v -> Updater.showInstallPermissionDialog(
                    this, cAccent, cSurface, cText, cMuted));
        }
        root.addView(upd);

        // ----- Dados -----
        root.addView(sectionTitle("Dados do monitoramento"));
        LinearLayout dados = cardBox();
        dados.setPadding(dp(16), dp(16), dp(16), dp(16));
        long lastSync = prefs().getLong(P_LAST_SYNC, 0);
        dados.addView(text(lastSync > 0
                ? "Última sincronização: " + fmtDateTime(lastSync)
                : "Usando os dados salvos no aplicativo (dia 0).", 13.5f, cText, false));
        TextView src = text("Fonte: repositório público radar-ofertas no GitHub. " +
                "Sem conexão ou sem repositório publicado, o aplicativo mantém o último dado bom.",
                12.5f, cMuted, false);
        src.setLineSpacing(0, 1.3f);
        src.setPadding(0, dp(8), 0, 0);
        dados.addView(src);
        Button syncBtn = secondaryButton("Sincronizar dados agora");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, dp(14), 0, 0);
        dados.addView(syncBtn, slp);
        syncBtn.setOnClickListener(v -> sync(true));
        Button report = secondaryButton("Compartilhar relatório completo");
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMargins(0, dp(10), 0, 0);
        dados.addView(report, rlp);
        report.setOnClickListener(v -> shareReport());
        Button clear = secondaryButton("Apagar dados salvos e voltar ao dia 0");
        LinearLayout.LayoutParams clp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp2.setMargins(0, dp(10), 0, 0);
        dados.addView(clear, clp2);
        clear.setOnClickListener(v -> confirmClearCache());
        root.addView(dados);

        // ----- Sobre / diagnóstico -----
        root.addView(sectionTitle("Sobre"));
        LinearLayout about = cardBox();
        about.setPadding(dp(16), dp(16), dp(16), dp(16));
        about.addView(text("Radar das Ofertas", 15, cText, true));
        TextView info = text("Acompanha as ofertas validadas em monitoramento, com " +
                "anúncios, página de vendas, favoritos e anotações. Suas personalizações, " +
                "favoritas e anotações ficam salvas no celular e sobrevivem às atualizações.",
                13, cMuted, false);
        info.setLineSpacing(0, 1.3f);
        info.setPadding(0, dp(8), 0, 0);
        about.addView(info);
        String diag = prefs().getString(Updater.K_DIAG, "");
        if (!diag.isEmpty()) {
            TextView dl = text("REGISTRO RECENTE", 10.5f, cMuted, true);
            dl.setPadding(0, dp(16), 0, dp(6));
            about.addView(dl);
            TextView dv = text(diag, 12, cFaint, false);
            dv.setLineSpacing(0, 1.35f);
            about.addView(dv);
            TextView copyDiag = text("Copiar registro", 13, cAccent, true);
            copyDiag.setPadding(0, dp(12), 0, 0);
            copyDiag.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("diagnostico", diag));
                toast("Registro copiado.");
            });
            about.addView(copyDiag);
        }
        root.addView(about);
    }

    View previewCard() {
        LinearLayout box = col();
        box.setBackground(round(cSurface2, cLine, cornerRadius()));
        int pad = compact() ? 12 : 16;
        box.setPadding(dp(pad), dp(pad - 2), dp(pad), dp(pad - 2));
        LinearLayout head = row();
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView pos = text("1", 13, cFaint, true);
        pos.setMinWidth(dp(22));
        head.addView(pos);
        LinearLayout nameBox = col();
        nameBox.addView(text("Mundo das Engenhocas", 16, cText, true));
        nameBox.addView(text("200 projetos de engenharia infantil", 12, cMuted, false));
        head.addView(nameBox, weight(1));
        LinearLayout notaBox = col();
        notaBox.setGravity(Gravity.CENTER);
        notaBox.setBackground(round(soft(cAccent), Color.TRANSPARENT, cornerRadius() - 4));
        notaBox.setPadding(dp(12), dp(6), dp(12), dp(6));
        TextView nota = text("88", 19, cAccent, true);
        nota.setGravity(Gravity.CENTER);
        notaBox.addView(nota);
        TextView lbl = text("nota", 9.5f, cMuted, false);
        lbl.setGravity(Gravity.CENTER);
        notaBox.addView(lbl);
        head.addView(notaBox);
        box.addView(head);
        LinearLayout metrics = row();
        metrics.setGravity(Gravity.CENTER_VERTICAL);
        metrics.setPadding(dp(22), dp(12), 0, 0);
        metrics.addView(metric("17", "anúncios"), weight(1));
        metrics.addView(metric("17", "vídeos"), weight(1));
        metrics.addView(metric("R$9,90 → R$26,90", "entrada → completo"), weight(1.4f));
        metrics.addView(statusPill("base"));
        box.addView(metrics);
        return box;
    }

    View accentRow() {
        LinearLayout rowLayout = row();
        rowLayout.setGravity(Gravity.CENTER_VERTICAL);
        int selected = prefs().getInt(P_ACCENT, 0);
        for (int i = 0; i < ACCENTS.length; i++) {
            final int idx = i;
            FrameLayout swatch = new FrameLayout(this);
            swatch.setContentDescription(ACCENT_NAMES[i]);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(ACCENTS[i]);
            if (i == selected) g.setStroke(dp(3), cText);
            swatch.setBackground(g);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(40), dp(40));
            lp.setMargins(0, 0, dp(12), 0);
            swatch.setLayoutParams(lp);
            swatch.setOnClickListener(v -> {
                prefs().edit().putInt(P_ACCENT, idx).apply();
                render();
            });
            rowLayout.addView(swatch);
        }
        return rowLayout;
    }

    interface ToggleListener { void onChange(boolean on); }

    View toggleRow(String title, String subtitle, boolean value, ToggleListener listener) {
        LinearLayout rowLayout = row();
        rowLayout.setGravity(Gravity.CENTER_VERTICAL);
        rowLayout.setPadding(0, dp(10), 0, dp(10));
        LinearLayout box = col();
        box.addView(text(title, 14.5f, cText, false));
        TextView sub = text(subtitle, 12, cMuted, false);
        sub.setPadding(0, dp(2), dp(12), 0);
        sub.setLineSpacing(0, 1.25f);
        box.addView(sub);
        rowLayout.addView(box, weight(1));
        Switch sw = new Switch(this);
        sw.setChecked(value);
        sw.setShowText(false);
        ColorStateList thumb = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, dark ? Color.parseColor("#8A8A9A") : Color.WHITE});
        ColorStateList track = new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{cAccent, cSurface2});
        sw.setThumbTintList(thumb);
        sw.setTrackTintList(track);
        sw.setOnCheckedChangeListener((button, isChecked) -> listener.onChange(isChecked));
        rowLayout.addView(sw);
        rowLayout.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
        return rowLayout;
    }

    TextView settingLabel(String label) {
        TextView t = text(label, 13, cMuted, true);
        t.setPadding(0, dp(18), 0, dp(10));
        return t;
    }

    TextView statusPillCustom(String label, int color) {
        TextView t = text(label, 11.5f, color, true);
        t.setBackground(round(soft(color), Color.TRANSPARENT, 999));
        t.setPadding(dp(12), dp(6), dp(12), dp(6));
        return t;
    }

    void confirmClearCache() {
        new AlertDialog.Builder(this)
                .setTitle("Apagar dados salvos?")
                .setMessage("O aplicativo volta aos dados do dia 0 embutidos. " +
                        "Favoritas, anotações e personalização continuam salvas.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Apagar", (d, w) -> {
                    prefs().edit().remove(KEY_CACHE).remove(P_LAST_SYNC).apply();
                    data = loadLocal();
                    lastSyncError = null;
                    render();
                    sync(false);
                    toast("Dados apagados. Mostrando o dia 0.");
                })
                .show();
    }

    // ---------- ações de atualização ----------

    void checkUpdateManual() {
        if (checkingUpdate) return;
        checkingUpdate = true;
        if ("settings".equals(screen)) render();
        Updater.checkAsync(this, true, (available, message) -> {
            checkingUpdate = false;
            toast(message);
            render();
        });
    }

    void startUpdate() {
        Updater.downloadAndInstall(this, cAccent, cSurface, cText, cMuted);
    }

    // ---------- helpers de layout ----------

    int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    LinearLayout col() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * textScale());
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    GradientDrawable round(int fill, int stroke, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(Math.max(0, radiusDp)));
        if (stroke != Color.TRANSPARENT) g.setStroke(dp(1), stroke);
        return g;
    }

    LinearLayout cardBox() {
        LinearLayout box = col();
        box.setBackground(round(cSurface, cLine, cornerRadius()));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(12), 0, 0);
        box.setLayoutParams(lp);
        return box;
    }

    View divider() {
        View v = new View(this);
        v.setBackgroundColor(cLine);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(1)));
        return v;
    }

    View dividerSpaced() {
        LinearLayout wrap = col();
        wrap.setPadding(0, dp(14), 0, dp(2));
        wrap.addView(divider());
        return wrap;
    }

    View spacerView(int h) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(h)));
        return v;
    }

    TextView sectionTitle(String s) {
        TextView t = text(s, 15.5f, cText, true);
        t.setPadding(dp(2), dp(26), 0, 0);
        return t;
    }

    Button primaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * textScale());
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMinHeight(dp(50));
        b.setTextColor(Color.WHITE);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(round(cAccent, cAccent, 999));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    Button secondaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14 * textScale());
        b.setAllCaps(false);
        b.setSingleLine(false);
        b.setMinHeight(dp(50));
        b.setTextColor(cText);
        b.setBackground(round(cSurface2, cLine, 999));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        return b;
    }

    interface SegmentListener { void onSelect(int index); }

    LinearLayout segmented(String[] labels, int selected, SegmentListener listener) {
        LinearLayout wrap = row();
        wrap.setBackground(round(cSurface2, cLine, 999));
        wrap.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView t = text(labels[i], 13, i == selected ? Color.WHITE : cMuted, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(6), dp(10), dp(6), dp(10));
            if (i == selected) t.setBackground(round(cAccent, cAccent, 999));
            t.setOnClickListener(v -> listener.onSelect(idx));
            ripple(t);
            wrap.addView(t, weight(1));
        }
        return wrap;
    }

    void ripple(View v) {
        if (Build.VERSION.SDK_INT >= 23) {
            v.setForeground(new RippleDrawable(
                    ColorStateList.valueOf(soft(cAccent)), null, null));
        }
    }

    void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }

    static String fmtDate(String iso) {
        if (iso == null || iso.length() < 10) return iso == null ? "" : iso;
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    static String fmtTime(long millis) {
        return new SimpleDateFormat("dd/MM 'às' HH:mm", Locale.forLanguageTag("pt-BR"))
                .format(new Date(millis));
    }

    static String fmtAge(long millis) {
        long diff = Math.max(0, System.currentTimeMillis() - millis);
        long min = diff / 60000;
        if (min < 1) return "agora há pouco";
        if (min < 60) return "há " + min + (min == 1 ? " minuto" : " minutos");
        long h = min / 60;
        if (h < 24) return "há " + h + (h == 1 ? " hora" : " horas");
        long d = h / 24;
        return "há " + d + (d == 1 ? " dia" : " dias");
    }

    static String fmtDateTime(long millis) {
        return fmtTime(millis);
    }

    // ---------- desenhos próprios (ícones e gráfico) ----------

    static class RadarMark extends View {
        final int accent, fg;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        RadarMark(Context c, int accent, int fg) {
            super(c);
            this.accent = accent;
            this.fg = fg;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 2;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(r * 0.09f);
            p.setColor(accent);
            canvas.drawCircle(cx, cy, r * 0.92f, p);
            canvas.drawCircle(cx, cy, r * 0.58f, p);
            p.setColor(fg);
            p.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawLine(cx, cy, cx + r * 0.66f, cy - r * 0.66f, p);
            p.setStyle(Paint.Style.FILL);
            p.setColor(accent);
            canvas.drawCircle(cx, cy, r * 0.16f, p);
            p.setColor(Color.parseColor("#F5A524"));
            canvas.drawCircle(cx + r * 0.48f, cy - r * 0.34f, r * 0.13f, p);
        }
    }

    static class IconView extends View {
        static final int GEAR = 1, REFRESH = 2, BACK = 3;
        final int kind, color;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
            p.setColor(color);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f;
            p.setStrokeWidth(r * 0.16f);
            if (kind == GEAR) {
                // Dentes da engrenagem
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    canvas.save();
                    canvas.rotate(i * 45f, cx, cy);
                    RectF tooth = new RectF(cx - r * 0.16f, cy - r * 0.98f,
                            cx + r * 0.16f, cy - r * 0.62f);
                    canvas.drawRoundRect(tooth, r * 0.08f, r * 0.08f, p);
                    canvas.restore();
                }
                p.setStyle(Paint.Style.STROKE);
                canvas.drawCircle(cx, cy, r * 0.66f, p);
                canvas.drawCircle(cx, cy, r * 0.28f, p);
            } else if (kind == REFRESH) {
                RectF arc = new RectF(cx - r * 0.78f, cy - r * 0.78f,
                        cx + r * 0.78f, cy + r * 0.78f);
                canvas.drawArc(arc, -60, 300, false, p);
                Path arrow = new Path();
                float ax = cx + r * 0.78f * (float) Math.cos(Math.toRadians(-60));
                float ay = cy + r * 0.78f * (float) Math.sin(Math.toRadians(-60));
                arrow.moveTo(ax - r * 0.42f, ay - r * 0.05f);
                arrow.lineTo(ax, ay);
                arrow.lineTo(ax - r * 0.05f, ay + r * 0.42f);
                canvas.drawPath(arrow, p);
            } else if (kind == BACK) {
                Path chevron = new Path();
                chevron.moveTo(cx + r * 0.35f, cy - r * 0.7f);
                chevron.lineTo(cx - r * 0.35f, cy);
                chevron.lineTo(cx + r * 0.35f, cy + r * 0.7f);
                canvas.drawPath(chevron, p);
            }
        }
    }

    static class NotaRing extends View {
        final int nota, accent, track, fg;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint tp = new Paint(Paint.ANTI_ALIAS_FLAG);

        float sweepFraction = 1f;

        NotaRing(Context c, int nota, int accent, int track, int fg, boolean animate) {
            super(c);
            this.nota = nota;
            if (animate) {
                sweepFraction = 0f;
                ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
                va.setDuration(700);
                va.setInterpolator(new android.view.animation.DecelerateInterpolator());
                va.addUpdateListener(a -> {
                    sweepFraction = (float) a.getAnimatedValue();
                    invalidate();
                });
                va.start();
            }
            this.accent = accent;
            this.track = track;
            this.fg = fg;
            float density = c.getResources().getDisplayMetrics().density;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(4.5f * density);
            p.setStrokeCap(Paint.Cap.ROUND);
            tp.setColor(fg);
            tp.setTypeface(Typeface.DEFAULT_BOLD);
            tp.setTextAlign(Paint.Align.CENTER);
            tp.setTextSize(17 * c.getResources().getDisplayMetrics().scaledDensity);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - p.getStrokeWidth();
            RectF oval = new RectF(cx - r, cy - r, cx + r, cy + r);
            p.setColor(track);
            canvas.drawArc(oval, 0, 360, false, p);
            p.setColor(accent);
            canvas.drawArc(oval, -90, 360f * Math.max(0, Math.min(100, nota)) / 100f * sweepFraction, false, p);
            Paint.FontMetrics fm = tp.getFontMetrics();
            canvas.drawText(String.valueOf(nota), cx, cy - (fm.ascent + fm.descent) / 2f, tp);
        }
    }

    static class Sparkline extends View {
        final List<Integer> values;
        final int accent, muted, lineColor;
        final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);

        Sparkline(Context c, List<Integer> values, int accent, int muted, int lineColor) {
            super(c);
            this.values = values;
            this.accent = accent;
            this.muted = muted;
            this.lineColor = lineColor;
            float density = c.getResources().getDisplayMetrics().density;
            line.setColor(accent);
            line.setStrokeWidth(2.4f * density);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            dot.setColor(accent);
            label.setColor(muted);
            label.setTextSize(11 * c.getResources().getDisplayMetrics().scaledDensity);
            grid.setColor(lineColor);
            grid.setStrokeWidth(density);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (values.size() < 2) return;
            float density = getResources().getDisplayMetrics().density;
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            for (int v : values) { min = Math.min(min, v); max = Math.max(max, v); }
            if (max == min) max = min + 1;
            float padX = 16 * density, padTop = 18 * density, padBot = 6 * density;
            float w = getWidth() - padX * 2;
            float h = getHeight() - padTop - padBot;
            canvas.drawLine(padX, padTop + h, getWidth() - padX, padTop + h, grid);
            Path path = new Path();
            float[] xs = new float[values.size()];
            float[] ys = new float[values.size()];
            for (int i = 0; i < values.size(); i++) {
                xs[i] = padX + w * i / (values.size() - 1);
                ys[i] = padTop + h * (1f - (values.get(i) - min) / (float) (max - min));
                if (i == 0) path.moveTo(xs[i], ys[i]); else path.lineTo(xs[i], ys[i]);
            }
            // Área suave sob a linha
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(Color.argb(36, Color.red(accent), Color.green(accent), Color.blue(accent)));
            fill.setStyle(Paint.Style.FILL);
            Path area = new Path(path);
            area.lineTo(xs[xs.length - 1], padTop + h);
            area.lineTo(xs[0], padTop + h);
            area.close();
            canvas.drawPath(area, fill);
            // Linha tracejada no nível do dia 0, para ver se subiu ou caiu
            Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
            base.setColor(muted);
            base.setStrokeWidth(density);
            base.setPathEffect(new DashPathEffect(new float[]{6 * density, 5 * density}, 0));
            canvas.drawLine(padX, ys[0], getWidth() - padX, ys[0], base);
            canvas.drawPath(path, line);
            for (int i = 0; i < values.size(); i++) {
                canvas.drawCircle(xs[i], ys[i], 3.2f * density, dot);
                String s = String.valueOf(values.get(i));
                canvas.drawText(s, xs[i] - label.measureText(s) / 2, ys[i] - 8 * density, label);
            }
        }
    }
}
