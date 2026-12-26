package com.fabricio.radar;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Base64;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Atualização do aplicativo pelo repositório público no GitHub.
 * O repositório guarda version.json e o APK em base64 (radar-ofertas.apk.b64),
 * porque a publicação é feita só com arquivos de texto. O app baixa, confere o
 * SHA-256 e o pacote/versão antes de pedir a instalação ao Android.
 */
public final class Updater {

    static final String REPO_BASE =
            "https://raw.githubusercontent.com/fabriciobomfin/radar-ofertas/main/";
    static final String VERSION_URL = REPO_BASE + "version.json";
    static final String PREFS = "radar";

    static final String K_LAST_CHECK = "upd_last_check";
    static final String K_AVAIL_CODE = "upd_avail_code";
    static final String K_AVAIL_NAME = "upd_avail_name";
    static final String K_AVAIL_NOTES = "upd_avail_notes";
    static final String K_AVAIL_SHA = "upd_avail_sha";
    static final String K_AVAIL_URL = "upd_avail_url";
    static final String K_AVAIL_SIZE = "upd_avail_size";
    static final String K_NOTIFIED = "upd_notified_code";
    static final String K_AUTO = "upd_auto";
    static final String K_NOTIFY = "upd_notify";
    static final String K_DIAG = "diag_log";

    static final long CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000;
    static final String CHANNEL = "atualizacoes_silenciosas";
    static final int NOTIF_ID = 42;

    private Updater() {}

    interface CheckCallback {
        void onResult(boolean updateAvailable, String message);
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static int currentVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return (int) (Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode);
        } catch (Exception e) {
            return 0;
        }
    }

    static String currentVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    static boolean autoEnabled(Context c) { return prefs(c).getBoolean(K_AUTO, true); }
    static boolean notifyEnabled(Context c) { return prefs(c).getBoolean(K_NOTIFY, true); }

    static boolean updateAvailable(Context c) {
        return prefs(c).getInt(K_AVAIL_CODE, 0) > currentVersionCode(c);
    }

    static void log(Context c, String msg) {
        try {
            String stamp = new SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("pt-BR"))
                    .format(new Date());
            String old = prefs(c).getString(K_DIAG, "");
            String next = stamp + " · " + msg + (old.isEmpty() ? "" : "\n" + old);
            if (next.length() > 2400) next = next.substring(0, 2400);
            prefs(c).edit().putString(K_DIAG, next).apply();
        } catch (Exception ignored) {}
    }

    // ---------- verificação ----------

    static void checkAsync(Context ctx, boolean manual, CheckCallback cb) {
        Context app = ctx.getApplicationContext();
        new Thread(() -> {
            String message;
            boolean available = false;
            try {
                String body = httpGet(VERSION_URL);
                JSONObject v = new JSONObject(body);
                int code = v.optInt("versionCode", 0);
                String name = v.optString("versionName", "");
                String sha = v.optString("sha256", "");
                String apkUrl = v.optString("apkUrl", REPO_BASE + "radar-ofertas.apk.b64");
                StringBuilder notes = new StringBuilder();
                JSONArray arr = v.optJSONArray("notes");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        if (notes.length() > 0) notes.append("\n");
                        notes.append("• ").append(arr.optString(i));
                    }
                }
                if (!apkUrl.startsWith(REPO_BASE)) {
                    throw new IllegalStateException("endereço de atualização fora do repositório");
                }
                prefs(app).edit()
                        .putLong(K_LAST_CHECK, System.currentTimeMillis())
                        .putInt(K_AVAIL_CODE, code)
                        .putString(K_AVAIL_NAME, name)
                        .putString(K_AVAIL_NOTES, notes.toString())
                        .putString(K_AVAIL_SHA, sha)
                        .putString(K_AVAIL_URL, apkUrl)
                        .putLong(K_AVAIL_SIZE, v.optLong("sizeBytes", 0))
                        .apply();
                available = code > currentVersionCode(app);
                if (available) {
                    message = "Nova versão " + name + " disponível.";
                    log(app, "Atualização " + name + " (código " + code + ") encontrada.");
                    maybeNotify(app, code, name, notes.toString());
                } else {
                    message = "Você já está na versão mais recente (" +
                            currentVersionName(app) + ").";
                    if (manual) log(app, "Verificação manual: já está atualizado.");
                }
            } catch (Exception e) {
                prefs(app).edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).apply();
                message = "Não consegui verificar agora. O repositório de atualizações " +
                        "pode ainda não estar publicado ou a conexão falhou.";
                log(app, "Falha ao verificar atualização: " + e.getClass().getSimpleName());
                available = updateAvailable(app);
            }
            if (cb != null) {
                boolean av = available;
                String msg = message;
                if (ctx instanceof Activity) {
                    ((Activity) ctx).runOnUiThread(() -> cb.onResult(av, msg));
                } else {
                    cb.onResult(av, msg);
                }
            }
        }).start();
    }

    static String httpGet(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("Cache-Control", "no-cache");
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IllegalStateException("HTTP " + code);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buf = new char[8192];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            }
            return sb.toString();
        } finally {
            conn.disconnect();
        }
    }

    // ---------- notificação ----------

    static void maybeNotify(Context c, int code, String name, String notes) {
        if (!notifyEnabled(c)) return;
        if (prefs(c).getInt(K_NOTIFIED, 0) >= code) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.deleteNotificationChannel("atualizacoes");
            NotificationChannel ch = new NotificationChannel(CHANNEL,
                    "Atualizações do aplicativo", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Avisa na gaveta, sem interromper, quando uma nova versão do Radar das Ofertas estiver disponível.");
            ch.setSound(null, null);
            ch.enableVibration(false);
            ch.setShowBadge(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra("open_update", true);
        PendingIntent pi = PendingIntent.getActivity(c, 7, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String text = notes.isEmpty()
                ? "Toque para atualizar dentro do aplicativo."
                : notes.replace("\n", " ");
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(c, CHANNEL)
                : new Notification.Builder(c);
        Notification n = b
                .setSmallIcon(c.getResources().getIdentifier(
                        "ic_stat_radar", "drawable", c.getPackageName()))
                .setContentTitle("Radar das Ofertas " + name + " disponível")
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try {
            nm.notify(NOTIF_ID, n);
            prefs(c).edit().putInt(K_NOTIFIED, code).apply();
        } catch (SecurityException ignored) {
            // Sem permissão de notificação: o aviso continua dentro do app.
        }
    }

    // ---------- agendamento em segundo plano ----------

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = checkPendingIntent(c);
        if (autoEnabled(c)) {
            am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + CHECK_INTERVAL_MS,
                    CHECK_INTERVAL_MS, pi);
        } else {
            am.cancel(pi);
        }
    }

    static PendingIntent checkPendingIntent(Context c) {
        Intent i = new Intent(c, UpdateReceiver.class);
        i.setAction(UpdateReceiver.ACTION_CHECK);
        return PendingIntent.getBroadcast(c, 11, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------- download e instalação ----------

    static void downloadAndInstall(Activity activity, int accent, int surface, int textColor,
                                   int mutedColor) {
        if (Build.VERSION.SDK_INT >= 26 &&
                !activity.getPackageManager().canRequestPackageInstalls()) {
            showInstallPermissionDialog(activity, accent, surface, textColor, mutedColor);
            return;
        }
        SharedPreferences p = prefs(activity);
        String url = p.getString(K_AVAIL_URL, REPO_BASE + "radar-ofertas.apk.b64");
        String sha = p.getString(K_AVAIL_SHA, "");
        String name = p.getString(K_AVAIL_NAME, "");

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 22);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(surface);
        bg.setCornerRadius(dp(activity, 20));
        box.setBackground(bg);

        TextView title = new TextView(activity);
        title.setText("Atualizando para a versão " + name);
        title.setTextColor(textColor);
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(title);

        TextView status = new TextView(activity);
        status.setText("Baixando do GitHub…");
        status.setTextColor(mutedColor);
        status.setTextSize(14);
        status.setPadding(0, dp(activity, 10), 0, dp(activity, 14));
        box.addView(status);

        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        box.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button cancel = new Button(activity);
        cancel.setText("Cancelar");
        cancel.setAllCaps(false);
        cancel.setTextColor(accent);
        cancel.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.END;
        clp.setMargins(0, dp(activity, 10), 0, 0);
        box.addView(cancel, clp);

        dialog.setContentView(box);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.88),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();

        final boolean[] cancelled = {false};
        cancel.setOnClickListener(v -> {
            cancelled[0] = true;
            dialog.dismiss();
        });

        new Thread(() -> {
            try {
                String b64 = httpGet(url).replaceAll("\\s", "");
                if (cancelled[0]) return;
                activity.runOnUiThread(() -> status.setText("Conferindo o arquivo…"));
                byte[] apk = Base64.decode(b64, Base64.DEFAULT);
                if (sha != null && !sha.isEmpty()) {
                    String digest = sha256Hex(apk);
                    if (!digest.equalsIgnoreCase(sha)) {
                        throw new IllegalStateException("assinatura do arquivo não confere");
                    }
                }
                File dir = new File(activity.getCacheDir(), "update");
                if (!dir.exists()) dir.mkdirs();
                File tmp = new File(dir, "radar-update.tmp");
                File dest = new File(dir, "radar-update.apk");
                try (FileOutputStream out = new FileOutputStream(tmp)) {
                    out.write(apk);
                }
                if (dest.exists()) dest.delete();
                if (!tmp.renameTo(dest)) throw new IllegalStateException("não consegui preparar o arquivo");

                PackageInfo archive = activity.getPackageManager()
                        .getPackageArchiveInfo(dest.getAbsolutePath(), 0);
                if (archive == null || !activity.getPackageName().equals(archive.packageName)) {
                    throw new IllegalStateException("o arquivo não é deste aplicativo");
                }
                int archiveCode = (int) (Build.VERSION.SDK_INT >= 28
                        ? archive.getLongVersionCode() : archive.versionCode);
                if (archiveCode <= currentVersionCode(activity)) {
                    throw new IllegalStateException("a versão baixada não é mais nova");
                }
                if (cancelled[0]) return;
                activity.runOnUiThread(() -> {
                    status.setText("Abrindo a instalação do Android…");
                    bar.setIndeterminate(true);
                });
                install(activity, dest);
                activity.runOnUiThread(dialog::dismiss);
                log(activity, "Download da versão " + name + " conferido; instalação iniciada.");
            } catch (Exception e) {
                log(activity, "Falha na atualização: " + e.getMessage());
                activity.runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(activity,
                            "Não consegui atualizar: " + e.getMessage(),
                            Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    static void install(Context c, File apk) throws Exception {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        int sessionId = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (OutputStream out = session.openWrite("radar.apk", 0, apk.length());
                 InputStream in = new java.io.FileInputStream(apk)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent result = new Intent(c, UpdateReceiver.class);
            result.setAction(UpdateReceiver.ACTION_INSTALL_RESULT);
            PendingIntent pi = PendingIntent.getBroadcast(c, sessionId, result,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            session.commit(pi.getIntentSender());
        }
    }

    static void showInstallPermissionDialog(Activity activity, int accent, int surface,
                                            int textColor, int mutedColor) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 22);
        box.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(surface);
        bg.setCornerRadius(dp(activity, 20));
        box.setBackground(bg);
        TextView title = new TextView(activity);
        title.setText("Permitir atualização pelo aplicativo");
        title.setTextColor(textColor);
        title.setTextSize(17);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        box.addView(title);
        TextView body = new TextView(activity);
        body.setText("Para o Radar instalar as próprias atualizações, o Android pede " +
                "uma permissão única: permitir que este aplicativo instale outros " +
                "aplicativos. É só ativar uma vez; depois as atualizações acontecem " +
                "por aqui, sem baixar APK manualmente.");
        body.setTextColor(mutedColor);
        body.setTextSize(14);
        body.setLineSpacing(0, 1.3f);
        body.setPadding(0, dp(activity, 10), 0, dp(activity, 16));
        box.addView(body);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.END);
        Button later = new Button(activity);
        later.setText("Agora não");
        later.setAllCaps(false);
        later.setTextColor(mutedColor);
        later.setBackgroundColor(Color.TRANSPARENT);
        later.setOnClickListener(v -> dialog.dismiss());
        row.addView(later);
        Button allow = new Button(activity);
        allow.setText("Permitir");
        allow.setAllCaps(false);
        allow.setTextColor(Color.WHITE);
        GradientDrawable abg = new GradientDrawable();
        abg.setColor(accent);
        abg.setCornerRadius(dp(activity, 999));
        allow.setBackground(abg);
        allow.setPadding(dp(activity, 22), dp(activity, 10), dp(activity, 22), dp(activity, 10));
        allow.setOnClickListener(v -> {
            dialog.dismiss();
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + activity.getPackageName()));
                activity.startActivity(i);
            } catch (Exception e) {
                Toast.makeText(activity, "Abra Ajustes > Aplicativos > Radar das Ofertas " +
                        "> Instalar aplicativos desconhecidos.", Toast.LENGTH_LONG).show();
            }
        });
        row.addView(allow);
        box.addView(row);
        dialog.setContentView(box);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.88),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
    }

    static String sha256Hex(byte[] data) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(data);
        StringBuilder sb = new StringBuilder();
        for (byte b : digest) sb.append(String.format(Locale.US, "%02x", b));
        return sb.toString();
    }

    static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
