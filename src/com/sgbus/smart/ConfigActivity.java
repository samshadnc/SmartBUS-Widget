package com.sgbus.smart;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class ConfigActivity extends Activity {

    static final int GLOBAL_ID = -1;

    private int widgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
    private boolean isStandalone = false;

    private EditText inputBus, inputStop1, inputLabel1, inputStop2, inputLabel2;
    private TextView textGwHome, textGwDest, btnFmtAbs, btnFmtRel;
    private String timeMode = "abs"; // "abs" or "rel"

    // Temporarily held until Save is tapped
    private String pendingGwHome = null;
    private String pendingGwDest = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setResult(RESULT_CANCELED);
        setContentView(R.layout.config_activity);

        widgetId = getIntent().getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID);
        isStandalone = (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID);

        inputBus    = findViewById(R.id.input_bus);
        inputStop1  = findViewById(R.id.input_stop1);
        inputLabel1 = findViewById(R.id.input_label1);
        inputStop2  = findViewById(R.id.input_stop2);
        inputLabel2 = findViewById(R.id.input_label2);
        textGwHome  = findViewById(R.id.text_gw_home);
        textGwDest  = findViewById(R.id.text_gw_dest);
        btnFmtAbs   = findViewById(R.id.btn_fmt_abs);
        btnFmtRel   = findViewById(R.id.btn_fmt_rel);

        final int readId = isStandalone ? GLOBAL_ID : widgetId;
        inputBus.setText(   SmartWidgetProvider.pref(this, readId, "_bus",    "33"));
        inputStop1.setText( SmartWidgetProvider.pref(this, readId, "_stop1",  "19089"));
        inputLabel1.setText(SmartWidgetProvider.pref(this, readId, "_label1", "To NUS"));
        inputStop2.setText( SmartWidgetProvider.pref(this, readId, "_stop2",  "16151"));
        inputLabel2.setText(SmartWidgetProvider.pref(this, readId, "_label2", "To Home"));

        String savedGwHome = SmartWidgetProvider.pref(this, readId, "_wifi1", "");
        String savedGwDest = SmartWidgetProvider.pref(this, readId, "_wifi2", "");
        textGwHome.setText(savedGwHome.isEmpty() ? "Not saved" : savedGwHome);
        textGwDest.setText(savedGwDest.isEmpty() ? "Not saved" : savedGwDest);

        // Time format toggle
        timeMode = SmartWidgetProvider.pref(this, readId, "_timemode", "abs");
        updateFmtButtons();
        btnFmtAbs.setOnClickListener(v -> { timeMode = "abs"; updateFmtButtons(); });
        btnFmtRel.setOnClickListener(v -> { timeMode = "rel"; updateFmtButtons(); });

        TextView btnAdd        = findViewById(R.id.btn_add);
        TextView permNote      = findViewById(R.id.perm_note);
        TextView btnDetectHome = findViewById(R.id.btn_detect_home);
        TextView btnDetectDest = findViewById(R.id.btn_detect_dest);

        btnAdd.setText(isStandalone ? "Save Settings" : "Add Widget");
        if (isStandalone) {
            permNote.setText("Tap 'Detect Now' while connected to each network. No location permission needed.");
        }

        btnDetectHome.setOnClickListener(v -> {
            String gw = SmartWidgetProvider.getCurrentGateway(this);
            if (gw.isEmpty()) {
                Toast.makeText(this, "Not connected to WiFi", Toast.LENGTH_SHORT).show();
            } else {
                String current = pendingGwHome != null ? pendingGwHome
                               : SmartWidgetProvider.pref(this, readId, "_wifi1", "");
                pendingGwHome = appendGateway(current, gw);
                textGwHome.setText(pendingGwHome);
                Toast.makeText(this, "Added: " + gw, Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_clear_home).setOnClickListener(v -> {
            pendingGwHome = "";
            textGwHome.setText("Not saved");
        });

        btnDetectDest.setOnClickListener(v -> {
            String gw = SmartWidgetProvider.getCurrentGateway(this);
            if (gw.isEmpty()) {
                Toast.makeText(this, "Not connected to WiFi", Toast.LENGTH_SHORT).show();
            } else {
                String current = pendingGwDest != null ? pendingGwDest
                               : SmartWidgetProvider.pref(this, readId, "_wifi2", "");
                pendingGwDest = appendGateway(current, gw);
                textGwDest.setText(pendingGwDest);
                Toast.makeText(this, "Added: " + gw, Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_clear_dest).setOnClickListener(v -> {
            pendingGwDest = "";
            textGwDest.setText("Not saved");
        });

        btnAdd.setOnClickListener(v -> saveAndFinish());

        findViewById(R.id.dev_website).setOnClickListener(v ->
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://samshadnc.com"))));

        findViewById(R.id.dev_github).setOnClickListener(v ->
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/samshadnc/SmartBUS-Widget"))));

        try {
            String version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            ((TextView) findViewById(R.id.text_version)).setText("Version " + version);
        } catch (Exception ignored) {}

        findViewById(R.id.btn_check_update).setOnClickListener(v -> checkForUpdate());

        findViewById(R.id.btn_share_app).setOnClickListener(v -> shareApp());

        findViewById(R.id.link_busrouter).setOnClickListener(v ->
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://busrouter.sg"))));

        findViewById(R.id.link_lta).setOnClickListener(v ->
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://data.gov.sg"))));
    }

    private void saveAndFinish() {
        String bus    = text(inputBus,    "33");
        String stop1  = text(inputStop1,  "19089");
        String label1 = text(inputLabel1, "To NUS");
        String stop2  = text(inputStop2,  "16151");
        String label2 = text(inputLabel2, "To Home");

        // Keep existing saved gateway if Detect was not tapped
        int readId = isStandalone ? GLOBAL_ID : widgetId;
        String gwHome = pendingGwHome != null ? pendingGwHome
                      : SmartWidgetProvider.pref(this, readId, "_wifi1", "");
        String gwDest = pendingGwDest != null ? pendingGwDest
                      : SmartWidgetProvider.pref(this, readId, "_wifi2", "");

        int saveId = isStandalone ? GLOBAL_ID : widgetId;
        SharedPreferences.Editor ed = getSharedPreferences("smart_bus_prefs", MODE_PRIVATE).edit();
        ed.putString(saveId + "_bus",    bus);
        ed.putString(saveId + "_stop1",  stop1);
        ed.putString(saveId + "_label1", label1);
        ed.putString(saveId + "_wifi1",  gwHome);
        ed.putString(saveId + "_stop2",  stop2);
        ed.putString(saveId + "_label2", label2);
        ed.putString(saveId + "_wifi2",    gwDest);
        ed.putString(saveId + "_timemode", timeMode);
        ed.apply();

        AppWidgetManager mgr = AppWidgetManager.getInstance(this);
        if (isStandalone) {
            int[] ids = mgr.getAppWidgetIds(new ComponentName(this, SmartWidgetProvider.class));
            for (int id : ids) SmartWidgetProvider.refreshWidget(this, mgr, id);
            Toast.makeText(this, "Settings saved!", Toast.LENGTH_SHORT).show();
            finish();
        } else {
            SmartWidgetProvider.refreshWidget(this, mgr, widgetId);
            Intent result = new Intent();
            result.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            setResult(RESULT_OK, result);
            finish();
        }
    }

    private void updateFmtButtons() {
        int active = android.graphics.Color.parseColor("#1d4ed8");
        int inactive = android.graphics.Color.parseColor("#1e293b");
        int activeText = android.graphics.Color.parseColor("#ffffff");
        int inactiveText = android.graphics.Color.parseColor("#64748b");
        if ("rel".equals(timeMode)) {
            btnFmtAbs.setBackgroundColor(inactive); btnFmtAbs.setTextColor(inactiveText);
            btnFmtRel.setBackgroundColor(active);   btnFmtRel.setTextColor(activeText);
        } else {
            btnFmtAbs.setBackgroundColor(active);   btnFmtAbs.setTextColor(activeText);
            btnFmtRel.setBackgroundColor(inactive); btnFmtRel.setTextColor(inactiveText);
        }
    }

    private static String appendGateway(String existing, String newGw) {
        if (existing.isEmpty()) return newGw;
        // Avoid duplicates
        for (String g : existing.split("\\|")) {
            if (g.trim().equals(newGw)) return existing;
        }
        return existing + "|" + newGw;
    }

    private static String text(EditText et, String fallback) {
        String s = et.getText().toString().trim();
        return s.isEmpty() ? fallback : s;
    }

    // Returns positive if v1 > v2, negative if v1 < v2, 0 if equal
    private static int compareVersions(String v1, String v2) {
        String[] p1 = v1.split("\\.");
        String[] p2 = v2.split("\\.");
        int len = Math.max(p1.length, p2.length);
        for (int i = 0; i < len; i++) {
            int n1 = i < p1.length ? Integer.parseInt(p1[i]) : 0;
            int n2 = i < p2.length ? Integer.parseInt(p2[i]) : 0;
            if (n1 != n2) return n1 - n2;
        }
        return 0;
    }

    private void checkForUpdate() {
        Toast.makeText(this, "Checking for updates…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                URL url = new URL("https://api.github.com/repos/samshadnc/SmartBUS-Widget/releases/latest");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                conn.setRequestProperty("User-Agent", "SmartBusWidget/1.0");
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                conn.disconnect();

                JSONObject json = new JSONObject(sb.toString());
                String latestTag = json.getString("tag_name");
                String latest = latestTag.startsWith("v") ? latestTag.substring(1) : latestTag;
                String current = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;

                if (compareVersions(latest, current) <= 0) {
                    runOnUiThread(() -> Toast.makeText(this,
                        "Already on latest version (" + current + ")", Toast.LENGTH_SHORT).show());
                    return;
                }

                // Find APK download URL in assets
                JSONArray assets = json.getJSONArray("assets");
                String downloadUrl = null;
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject asset = assets.getJSONObject(i);
                    if (asset.getString("name").endsWith(".apk")) {
                        downloadUrl = asset.getString("browser_download_url");
                        break;
                    }
                }
                if (downloadUrl == null) {
                    runOnUiThread(() -> Toast.makeText(this,
                        "Update v" + latest + " found but no APK attached yet", Toast.LENGTH_LONG).show());
                    return;
                }

                final String finalUrl = downloadUrl;
                final String finalVersion = latest;
                runOnUiThread(() ->
                    new AlertDialog.Builder(this)
                        .setTitle("Update available")
                        .setMessage("v" + finalVersion + " is available (you have v" + current + ").\n\nDownload and install now?")
                        .setPositiveButton("Update", (d, w) -> downloadAndInstall(finalUrl))
                        .setNegativeButton("Later", null)
                        .show());

            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                    "Update check failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void downloadAndInstall(String downloadUrl) {
        Toast.makeText(this, "Downloading update…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                // Follow redirects manually — GitHub redirects to objects.githubusercontent.com
                String urlStr = downloadUrl;
                HttpURLConnection conn = null;
                for (int hop = 0; hop < 5; hop++) {
                    conn = (HttpURLConnection) new URL(urlStr).openConnection();
                    conn.setConnectTimeout(30000);
                    conn.setReadTimeout(30000);
                    conn.setRequestProperty("User-Agent", "SmartBusWidget/1.0");
                    conn.setInstanceFollowRedirects(false);
                    int code = conn.getResponseCode();
                    if (code == HttpURLConnection.HTTP_MOVED_TEMP
                            || code == HttpURLConnection.HTTP_MOVED_PERM
                            || code == 307 || code == 308) {
                        String location = conn.getHeaderField("Location");
                        conn.disconnect();
                        urlStr = location;
                    } else {
                        break;
                    }
                }

                java.io.File dst = new java.io.File(getCacheDir(), "SmartBus.apk");
                try (java.io.InputStream in = conn.getInputStream();
                     java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                conn.disconnect();

                if (dst.length() < 10000) {
                    runOnUiThread(() -> Toast.makeText(this,
                        "Download failed — file too small, try again", Toast.LENGTH_LONG).show());
                    return;
                }

                runOnUiThread(() -> {
                    // Android 8+: check if this app is allowed to install packages
                    if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                        Toast.makeText(this,
                            "Enable 'Install unknown apps' for Smart Bus, then tap Update again",
                            Toast.LENGTH_LONG).show();
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                        return;
                    }
                    Uri uri = Uri.parse("content://com.sgbus.smart.provider/SmartBus.apk");
                    Intent install = new Intent(Intent.ACTION_VIEW);
                    install.setDataAndType(uri, "application/vnd.android.package-archive");
                    install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(install);
                });
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                    "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    private void shareApp() {
        Toast.makeText(this, "Preparing APK…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                // Copy the installed APK into cache so the provider can serve it
                java.io.File src = new java.io.File(getPackageCodePath());
                java.io.File dst = new java.io.File(getCacheDir(), "SmartBus.apk");
                try (java.io.FileInputStream in  = new java.io.FileInputStream(src);
                     java.io.FileOutputStream out = new java.io.FileOutputStream(dst)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }

                android.net.Uri uri = android.net.Uri.parse(
                    "content://com.sgbus.smart.provider/SmartBus.apk");
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("application/vnd.android.package-archive");
                share.putExtra(Intent.EXTRA_STREAM, uri);
                share.putExtra(Intent.EXTRA_SUBJECT, "Smart Bus Widget");
                share.putExtra(Intent.EXTRA_TEXT,
                    "Check out Smart Bus — a home screen widget for Singapore bus timings!\n\nDeveloped by Mohamed Samshad · samshadnc.com");
                share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

                runOnUiThread(() ->
                    startActivity(Intent.createChooser(share, "Share Smart Bus App")));

            } catch (Exception e) {
                runOnUiThread(() ->
                    Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }
}
