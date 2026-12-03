package com.sgbus.smart;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.DhcpInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.util.Log;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class SmartWidgetProvider extends AppWidgetProvider {

    static final String ACTION_REFRESH    = "com.sgbus.smart.ACTION_REFRESH";
    static final String ACTION_BURST_TICK = "com.sgbus.smart.ACTION_BURST_TICK";
    private static final long BURST_INTERVAL_MS = 10 * 60 * 1000L; // 10 min between ticks
    private static final long BURST_DURATION_MS = 30 * 60 * 1000L; // stop after 30 min
    private static final String PREF_LAST_TAP   = "last_tap_ms";
    private static final String TAG = "SmartBus";

    // Location constants
    static final int LOC_UNKNOWN = 0;
    static final int LOC_HOME    = 1; // at home stop → going to destination
    static final int LOC_DEST    = 2; // at destination → going home

    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        // Called when widget is first placed — fetch once, no recurring alarm
        Log.i(TAG, "onUpdate: widget placed/updated, ids=" + java.util.Arrays.toString(ids));
        for (int id : ids) showLoading(ctx, mgr, id);
        final PendingResult pr = goAsync();
        new Thread(() -> {
            for (int id : ids) doRefresh(ctx, mgr, id);
            pr.finish();
        }).start();
    }

    @Override
    public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        String action = intent.getAction();
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, SmartWidgetProvider.class));

        if (ACTION_REFRESH.equals(action)) {
            // User tapped the widget — start/restart burst window
            Log.i(TAG, "Tapped — starting burst (auto-refresh for 30 min)");
            ctx.getSharedPreferences("smart_bus_prefs", Context.MODE_PRIVATE)
               .edit().putLong(PREF_LAST_TAP, System.currentTimeMillis()).apply();
            for (int id : ids) showSpinning(mgr, ctx, id);
            final PendingResult pr = goAsync();
            new Thread(() -> {
                for (int id : ids) doRefresh(ctx, mgr, id);
                scheduleBurstTick(ctx);
                pr.finish();
            }).start();

        } else if (ACTION_BURST_TICK.equals(action)) {
            // Auto-refresh tick — fetch and reschedule if still within 30 min of last tap
            long lastTap = ctx.getSharedPreferences("smart_bus_prefs", Context.MODE_PRIVATE)
                              .getLong(PREF_LAST_TAP, 0);
            long elapsedMin = (System.currentTimeMillis() - lastTap) / 60000;
            Log.i(TAG, "Burst tick — " + elapsedMin + "min since tap");
            final PendingResult pr = goAsync();
            new Thread(() -> {
                for (int id : ids) doRefresh(ctx, mgr, id);
                long elapsed = System.currentTimeMillis() - lastTap;
                if (elapsed < BURST_DURATION_MS) {
                    Log.i(TAG, "Burst continuing — next tick in 10 min");
                    scheduleBurstTick(ctx);
                } else {
                    Log.i(TAG, "Burst ended — no more auto-refresh until next tap");
                }
                pr.finish();
            }).start();
        }
    }

    private static void showSpinning(AppWidgetManager mgr, Context ctx, int widgetId) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.smart_widget);

        // Flash rows bright, blank times — very visible even for a second
        rv.setInt(R.id.row1, "setBackgroundColor", Color.parseColor("#0f2d1a"));
        rv.setInt(R.id.row2, "setBackgroundColor", Color.parseColor("#0a1f35"));

        int dim = Color.parseColor("#374151");
        rv.setTextViewText(R.id.s1_next_bus,  ""); rv.setTextViewText(R.id.s1_next,  "·"); rv.setTextColor(R.id.s1_next,  dim);
        rv.setTextViewText(R.id.s1_next2_bus, ""); rv.setTextViewText(R.id.s1_next2, "·"); rv.setTextColor(R.id.s1_next2, dim);
        rv.setTextViewText(R.id.s1_next3_bus, ""); rv.setTextViewText(R.id.s1_next3, "·"); rv.setTextColor(R.id.s1_next3, dim);
        rv.setTextViewText(R.id.s2_next_bus,  ""); rv.setTextViewText(R.id.s2_next,  "·"); rv.setTextColor(R.id.s2_next,  dim);
        rv.setTextViewText(R.id.s2_next2_bus, ""); rv.setTextViewText(R.id.s2_next2, "·"); rv.setTextColor(R.id.s2_next2, dim);
        rv.setTextViewText(R.id.s2_next3_bus, ""); rv.setTextViewText(R.id.s2_next3, "·"); rv.setTextColor(R.id.s2_next3, dim);
        rv.setTextColor(R.id.label1, dim);
        rv.setTextColor(R.id.label2, dim);
        rv.setTextViewText(R.id.updated_text, "↺");
        rv.setTextViewText(R.id.location_status, "refreshing...");
        rv.setTextColor(R.id.location_status, dim);

        mgr.partiallyUpdateAppWidget(widgetId, rv);
    }

    // Called from ConfigActivity after setup
    static void refreshWidget(Context ctx, AppWidgetManager mgr, int widgetId) {
        new Thread(() -> doRefresh(ctx, mgr, widgetId)).start();
    }

    private static void doRefresh(Context ctx, AppWidgetManager mgr, int widgetId) {
        String bus      = pref(ctx, widgetId, "_bus",      "33");
        String stop1    = pref(ctx, widgetId, "_stop1",    "19089");
        String label1   = pref(ctx, widgetId, "_label1",   "To NUS");
        String wifi1    = pref(ctx, widgetId, "_wifi1",    "");
        String stop2    = pref(ctx, widgetId, "_stop2",    "16151");
        String label2   = pref(ctx, widgetId, "_label2",   "To Home");
        String wifi2    = pref(ctx, widgetId, "_wifi2",    "");
        String timeMode = pref(ctx, widgetId, "_timemode", "abs");

        Log.i(TAG, "--- Refresh widget#" + widgetId + " ---");
        Log.i(TAG, "  bus=" + bus + "  stop1=" + stop1 + " (" + label1 + ")  stop2=" + stop2 + " (" + label2 + ")  mode=" + timeMode);

        int location  = detectLocation(ctx, wifi1, wifi2);
        String[] arr1 = fetchBus(stop1, bus, timeMode);
        String[] arr2 = fetchBus(stop2, bus, timeMode);

        Log.i(TAG, "  " + label1 + ": " + java.util.Arrays.toString(arr1));
        Log.i(TAG, "  " + label2 + ": " + java.util.Arrays.toString(arr2));

        RemoteViews rv = buildViews(ctx, widgetId, label1, label2, arr1, arr2, location);
        mgr.updateAppWidget(widgetId, rv);
    }

    // ── Network detection (gateway IP — no location permission needed) ──────

    static int detectLocation(Context ctx, String gwHome, String gwDest) {
        String gw = getCurrentGateway(ctx);
        Log.i(TAG, "  gateway=" + (gw.isEmpty() ? "(none/no wifi)" : gw)
            + "  home_nets=" + (gwHome.isEmpty() ? "(not set)" : gwHome)
            + "  dest_nets=" + (gwDest.isEmpty() ? "(not set)" : gwDest));
        if (gw.isEmpty()) { Log.i(TAG, "  location=UNKNOWN (no wifi)"); return LOC_UNKNOWN; }
        if (matchesAny(gw, gwHome)) { Log.i(TAG, "  location=HOME");    return LOC_HOME; }
        if (matchesAny(gw, gwDest)) { Log.i(TAG, "  location=DEST");    return LOC_DEST; }
        Log.i(TAG, "  location=UNKNOWN (gateway not recognised)");
        return LOC_UNKNOWN;
    }

    private static boolean matchesAny(String gw, String pipeSeparated) {
        if (pipeSeparated.isEmpty()) return false;
        for (String g : pipeSeparated.split("\\|")) {
            if (gw.equals(g.trim())) return true;
        }
        return false;
    }

    static String getCurrentGateway(Context ctx) {
        try {
            WifiManager wm = (WifiManager) ctx.getApplicationContext()
                                              .getSystemService(Context.WIFI_SERVICE);
            if (wm == null || !wm.isWifiEnabled()) return "";
            DhcpInfo dhcp = wm.getDhcpInfo();
            if (dhcp == null || dhcp.gateway == 0) return "";
            int gw = dhcp.gateway;
            return String.format(java.util.Locale.US, "%d.%d.%d.%d",
                (gw & 0xff), (gw >> 8 & 0xff), (gw >> 16 & 0xff), (gw >> 24 & 0xff));
        } catch (Exception e) {
            return "";
        }
    }

    // ── View building ────────────────────────────────────────────────────────

    private static void showLoading(Context ctx, AppWidgetManager mgr, int widgetId) {
        String label1 = pref(ctx, widgetId, "_label1", "To NUS");
        String label2 = pref(ctx, widgetId, "_label2", "To Home");
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.smart_widget);
        rv.setTextViewText(R.id.label1, label1);
        rv.setTextViewText(R.id.label2, label2);
        rv.setTextViewText(R.id.s1_next_bus, ""); rv.setTextViewText(R.id.s1_next,  "…");
        rv.setTextViewText(R.id.s1_next2_bus, ""); rv.setTextViewText(R.id.s1_next2, "");
        rv.setTextViewText(R.id.s1_next3_bus, ""); rv.setTextViewText(R.id.s1_next3, "");
        rv.setTextViewText(R.id.s2_next_bus, ""); rv.setTextViewText(R.id.s2_next,  "…");
        rv.setTextViewText(R.id.s2_next2_bus, ""); rv.setTextViewText(R.id.s2_next2, "");
        rv.setTextViewText(R.id.s2_next3_bus, ""); rv.setTextViewText(R.id.s2_next3, "");
        rv.setTextViewText(R.id.location_status, "Smart Bus · loading…");
        rv.setTextViewText(R.id.updated_text, "");
        attachTap(ctx, rv);
        mgr.updateAppWidget(widgetId, rv);
    }

    private static RemoteViews buildViews(Context ctx, int widgetId,
                                          String label1, String label2,
                                          String[] arr1, String[] arr2,
                                          int location) {
        RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.smart_widget);

        // Clear any flash background from refresh animation
        rv.setInt(R.id.row1, "setBackgroundColor", Color.TRANSPARENT);
        rv.setInt(R.id.row2, "setBackgroundColor", Color.TRANSPARENT);

        // Colors based on location
        // LOC_HOME = at home, want to go to destination → highlight row1 (green)
        // LOC_DEST = at destination, want to go home    → highlight row2 (blue)
        boolean h1 = (location == LOC_HOME || location == LOC_UNKNOWN);
        boolean h2 = (location == LOC_DEST || location == LOC_UNKNOWN);
        // When location known, only highlight the relevant row
        if (location == LOC_HOME) { h1 = true;  h2 = false; }
        if (location == LOC_DEST) { h1 = false; h2 = true;  }

        // Label colors
        rv.setTextColor(R.id.label1, h1 ? Color.parseColor("#86efac") : Color.parseColor("#374151"));
        rv.setTextColor(R.id.label2, h2 ? Color.parseColor("#93c5fd") : Color.parseColor("#374151"));

        // Row 1 times (green shades)
        setSlot(rv, R.id.s1_next_bus,  R.id.s1_next,  arr1, 0, h1, "#4ade80");
        setSlot(rv, R.id.s1_next2_bus, R.id.s1_next2, arr1, 1, h1, "#4ade80");
        setSlot(rv, R.id.s1_next3_bus, R.id.s1_next3, arr1, 2, h1, "#4ade80");

        // Row 2 times (blue shades)
        setSlot(rv, R.id.s2_next_bus,  R.id.s2_next,  arr2, 0, h2, "#60a5fa");
        setSlot(rv, R.id.s2_next2_bus, R.id.s2_next2, arr2, 1, h2, "#60a5fa");
        setSlot(rv, R.id.s2_next3_bus, R.id.s2_next3, arr2, 2, h2, "#60a5fa");

        rv.setTextViewText(R.id.label1, label1);
        rv.setTextViewText(R.id.label2, label2);

        // Status line
        String locText;
        switch (location) {
            case LOC_HOME: locText = "Smart Bus · at home  " + label1 + " highlighted"; break;
            case LOC_DEST: locText = "Smart Bus · at dest  " + label2 + " highlighted"; break;
            default:       locText = "Smart Bus · WiFi unknown"; break;
        }
        rv.setTextViewText(R.id.location_status, locText);

        String now = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        rv.setTextViewText(R.id.updated_text, "↻ " + now);

        attachTap(ctx, rv);
        return rv;
    }

    private static void setSlot(RemoteViews rv, int busViewId, int timeViewId,
                                 String[] arr, int idx,
                                 boolean highlight, String activeColor) {
        // arr layout: [busNo0, time0, busNo1, time1, busNo2, time2]
        String busNo = (arr != null && idx * 2 < arr.length)         ? arr[idx * 2]     : "";
        String time  = (arr != null && idx * 2 + 1 < arr.length)     ? arr[idx * 2 + 1] : "—";
        if (time  == null || time.isEmpty())  time  = "—";
        if (busNo == null) busNo = "";

        rv.setTextViewText(busViewId, busNo);
        rv.setTextViewText(timeViewId, time);

        int timeColor = highlight ? arrivalColor(time, activeColor) : Color.parseColor("#374151");
        rv.setTextColor(timeViewId, timeColor);
        rv.setTextColor(busViewId, Color.parseColor("#374151"));
    }

    private static int arrivalColor(String text, String baseHex) {
        if ("Arr".equals(text)) return Color.parseColor("#f87171");
        if ("Err".equals(text) || "—".equals(text) || text.isEmpty()) return Color.parseColor("#374151");
        try {
            String[] parts = text.split(":");
            int arrH = Integer.parseInt(parts[0]);
            int arrM = Integer.parseInt(parts[1]);
            java.util.Calendar now = java.util.Calendar.getInstance();
            int diff = (arrH - now.get(java.util.Calendar.HOUR_OF_DAY)) * 60
                     + (arrM - now.get(java.util.Calendar.MINUTE));
            if (diff < 0) diff += 1440;
            if (diff < 5) return Color.parseColor("#f87171");
            if (diff < 9) return Color.parseColor("#fbbf24");
            return Color.parseColor(baseHex);
        } catch (Exception e) {
            return Color.parseColor(baseHex);
        }
    }

    private static void attachTap(Context ctx, RemoteViews rv) {
        Intent intent = new Intent(ctx, SmartWidgetProvider.class);
        intent.setAction(ACTION_REFRESH);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT |
            (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 0, intent, flags);
        rv.setOnClickPendingIntent(R.id.widget_root, pi);
    }

    // ── Network ──────────────────────────────────────────────────────────────

    // busNos may be comma-separated (e.g. "33,95"); fetches one stop, merges all matching buses
    private static String[] fetchBus(String stopId, String busNos, String timeMode) {
        try {
            Log.i(TAG, "  Fetching stop=" + stopId + " bus=" + busNos);
            URL url = new URL("https://arrivelah2.busrouter.sg/?id=" + stopId);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("User-Agent", "SmartBusWidget/1.0");
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            int httpCode = conn.getResponseCode();
            conn.disconnect();
            Log.i(TAG, "  HTTP " + httpCode + " for stop=" + stopId + " (" + sb.length() + " bytes)");

            // Build set of wanted bus numbers
            java.util.Set<String> wanted = new java.util.HashSet<>();
            for (String b : busNos.split(",")) {
                String t = b.trim();
                if (!t.isEmpty()) wanted.add(t);
            }

            JSONObject json = new JSONObject(sb.toString());
            JSONArray services = json.getJSONArray("services");

            boolean multiBus = wanted.size() > 1;

            // Collect all arrivals: parallel lists of (duration_ms, index), bus label, time
            java.util.List<long[]> durations  = new java.util.ArrayList<>();
            java.util.List<String> busLabels  = new java.util.ArrayList<>();
            java.util.List<String> timeLabels = new java.util.ArrayList<>();

            for (int i = 0; i < services.length(); i++) {
                JSONObject svc = services.getJSONObject(i);
                String no = svc.getString("no");
                if (!wanted.contains(no)) continue;
                for (String slot : new String[]{"next", "next2", "next3"}) {
                    try {
                        JSONObject bus = svc.getJSONObject(slot);
                        long ms = bus.getLong("duration_ms");
                        String time = ms <= 30000 ? "Arr"
                                    : "rel".equals(timeMode) ? (ms / 60000) + "m"
                                    : bus.getString("time").substring(11, 16);
                        durations.add(new long[]{ms, durations.size()});
                        // Bus number label shown only when multiple buses configured
                        busLabels.add(multiBus ? no : "");
                        timeLabels.add(time);
                    } catch (Exception ignored) {}
                }
            }

            if (durations.isEmpty()) {
                Log.w(TAG, "  No arrivals found for stop=" + stopId + " bus=" + busNos);
                return new String[]{"", "Err", "", "", "", ""};
            }

            // Sort by duration ascending
            durations.sort((a, b) -> Long.compare(a[0], b[0]));

            // Return as [busNo0, time0, busNo1, time1, busNo2, time2]
            String[] result = new String[]{"", "—", "", "", "", ""};
            for (int i = 0; i < Math.min(3, durations.size()); i++) {
                int idx = (int) durations.get(i)[1];
                result[i * 2]     = busLabels.get(idx);
                result[i * 2 + 1] = timeLabels.get(idx);
            }
            Log.i(TAG, "  Arrivals for stop=" + stopId + ": " + java.util.Arrays.toString(result));
            return result;

        } catch (Exception e) {
            Log.e(TAG, "  Fetch FAILED for stop=" + stopId + ": " + e.getMessage());
        }
        return new String[]{"", "Err", "", "", "", ""};
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    static String pref(Context ctx, int widgetId, String suffix, String def) {
        SharedPreferences sp = ctx.getSharedPreferences("smart_bus_prefs", Context.MODE_PRIVATE);
        // Check widget-specific first, then fall back to global (id=-1), then hardcoded default
        if (sp.contains(widgetId + suffix)) return sp.getString(widgetId + suffix, def);
        return sp.getString(ConfigActivity.GLOBAL_ID + suffix, def);
    }

    private static void scheduleBurstTick(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent intent = new Intent(ctx, SmartWidgetProvider.class);
        intent.setAction(ACTION_BURST_TICK);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT |
            (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        PendingIntent pi = PendingIntent.getBroadcast(ctx, 1, intent, flags);
        am.set(AlarmManager.RTC, System.currentTimeMillis() + BURST_INTERVAL_MS, pi);
    }
}
