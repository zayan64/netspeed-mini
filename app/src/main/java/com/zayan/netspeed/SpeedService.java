package com.zayan.netspeed;

import android.app.*;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.TrafficStats;
import android.os.*;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.*;
import android.widget.TextView;
import java.util.Locale;

public final class SpeedService extends Service {
    private static final String CH = "speed_overlay_ch";
    static final String EXTRA_X = "offset_x_dp";

    private static final int MODE_NONE = -1;
    private static final int MODE_TOTAL = 0;
    private static final int MODE_MOBILE = 1;
    private static final int MODE_WIFI_STATS = 2;
    private static final int MODE_TOTAL_HALF = 3;

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private TextView tv;
    private Handler h;
    private ConnectivityManager cm;
    private NetworkStatsManager nsm;
    private AppOpsManager aom;

    private volatile boolean vpnActive = false;
    private volatile boolean onMobile = false;
    private volatile boolean onWifi = false;

    private int lastMode = MODE_NONE;
    private long lastRx, lastMs;
    private String lastText = "";
    private boolean added = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() { update(); h.postDelayed(this, 1000L); }
    };

    private final ConnectivityManager.NetworkCallback defaultNetCb =
            new ConnectivityManager.NetworkCallback() {
        @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
            onWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            onMobile = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        }
        @Override public void onLost(Network n) {
            refreshNetworkState();
        }
    };

    private final ConnectivityManager.NetworkCallback vpnCb =
            new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { vpnActive = true; }
        @Override public void onLost(Network n) { refreshVpnState(); }
    };

    private final BroadcastReceiver sr = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                h.removeCallbacks(tick);
                if (tv != null) tv.setVisibility(View.GONE);
            } else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                if (tv != null) tv.setVisibility(View.VISIBLE);
                refreshNetworkState();
                reset();
                h.removeCallbacks(tick);
                h.post(tick);
            }
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        h = new Handler(Looper.getMainLooper());
        cm = getSystemService(ConnectivityManager.class);
        nsm = getSystemService(NetworkStatsManager.class);
        aom = getSystemService(AppOpsManager.class);

        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "NetSpeed",
                NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false); ch.setSound(null, null); ch.enableVibration(false);
        nm.createNotificationChannel(ch);
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_empty).setOngoing(true)
                .setShowWhen(false).setContentIntent(pi)
                .setContentTitle("NetSpeed running").build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);

        wm = getSystemService(WindowManager.class);
        tv = new TextView(this);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        tv.setAlpha(1f);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setSingleLine(true);
        tv.setText("0KB/s");
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        int barH = id > 0 ? getResources().getDimensionPixelSize(id) : dp(28);
        lp = new WindowManager.LayoutParams(-2, barH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = dp(getSharedPreferences(MainActivity.PREFS, MODE_PRIVATE)
                .getInt(MainActivity.KEY_X, 58));
        lp.y = 0; lp.alpha = 1f;
        if (Settings.canDrawOverlays(this)) { wm.addView(tv, lp); added = true; }

        if (cm != null) {
            refreshNetworkState();
            try {
                cm.registerDefaultNetworkCallback(defaultNetCb);
                NetworkRequest vpnReq = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
                        .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                        .build();
                cm.registerNetworkCallback(vpnReq, vpnCb);
            } catch (Exception ignored) {}
        }

        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(sr, f);
        reset();
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm == null || pm.isInteractive()) h.postDelayed(tick, 1000L);
    }

    @Override public int onStartCommand(Intent i, int f, int startId) {
        if (i != null && i.hasExtra(EXTRA_X) && added) {
            lp.x = dp(i.getIntExtra(EXTRA_X, 58));
            wm.updateViewLayout(tv, lp);
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        h.removeCallbacks(tick);
        unregisterReceiver(sr);
        if (cm != null) {
            try { cm.unregisterNetworkCallback(defaultNetCb); } catch (Exception ignored) {}
            try { cm.unregisterNetworkCallback(vpnCb); } catch (Exception ignored) {}
        }
        if (added && tv != null) { wm.removeView(tv); added = false; }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void refreshNetworkState() {
        if (cm == null) return;
        Network active = cm.getActiveNetwork();
        NetworkCapabilities caps = active != null ? cm.getNetworkCapabilities(active) : null;
        onWifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        onMobile = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR);
        refreshVpnState();
    }

    private void refreshVpnState() {
        if (cm == null) { vpnActive = false; return; }
        boolean found = false;
        try {
            for (Network net : cm.getAllNetworks()) {
                NetworkCapabilities c = cm.getNetworkCapabilities(net);
                if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                    found = true;
                    break;
                }
            }
        } catch (Exception ignored) {}
        vpnActive = found;
    }

    private boolean hasUsageStatsPermission() {
        if (aom == null) return false;
        try {
            int mode = aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private long queryWifiRxBytes() {
        if (nsm == null) return -1L;
        try {
            NetworkStats.Bucket b = nsm.querySummaryForDevice(
                    ConnectivityManager.TYPE_WIFI, null, 0L, System.currentTimeMillis());
            return b != null ? b.getRxBytes() : -1L;
        } catch (Exception e) {
            return -1L;
        }
    }

    private int pickMode() {
        if (!vpnActive) return MODE_TOTAL;
        if (onMobile && !onWifi) {
            return TrafficStats.getMobileRxBytes() != TrafficStats.UNSUPPORTED
                    ? MODE_MOBILE : MODE_TOTAL_HALF;
        }
        if (onWifi && hasUsageStatsPermission()) {
            return MODE_WIFI_STATS;
        }
        return MODE_TOTAL_HALF;
    }

    private long readRx(int mode) {
        if (mode == MODE_MOBILE) return TrafficStats.getMobileRxBytes();
        if (mode == MODE_WIFI_STATS) return queryWifiRxBytes();
        return TrafficStats.getTotalRxBytes();
    }

    private void reset() {
        int mode = pickMode();
        long rx = readRx(mode);
        if (rx < 0L) {
            mode = vpnActive ? MODE_TOTAL_HALF : MODE_TOTAL;
            rx = TrafficStats.getTotalRxBytes();
        }
        lastMode = mode;
        lastRx = rx;
        lastMs = SystemClock.elapsedRealtime();
        lastText = "";
    }

    private void update() {
        int mode = pickMode();
        long rx = readRx(mode);
        if (rx < 0L) {
            mode = vpnActive ? MODE_TOTAL_HALF : MODE_TOTAL;
            rx = TrafficStats.getTotalRxBytes();
        }
        long ms = SystemClock.elapsedRealtime();
        if (mode != lastMode || rx < lastRx) {
            lastMode = mode;
            lastRx = rx;
            lastMs = ms;
            return;
        }
        long dt = ms - lastMs;
        if (dt <= 0L) return;
        long d = rx - lastRx;
        // NetworkStatsManager flushes in buckets every few seconds; wait before showing 0B/s
        if (mode == MODE_WIFI_STATS && d == 0L && dt < 4000L) return;

        lastRx = rx;
        lastMs = ms;

        if (mode == MODE_TOTAL_HALF) d /= 2L;
        long bps = (d * 1000L) / dt;
        String t;
        if (bps < 1024L) t = bps + "B/s";
        else if (bps < 1048576L) t = (bps / 1024L) + "KB/s";
        else if (bps < 1073741824L) {
            double m = bps / 1048576.0;
            t = (m >= 100.0 ? String.valueOf((long) m) : String.format(Locale.US, "%.1f", m)) + "MB/s";
        } else t = String.format(Locale.US, "%.1fGB/s", bps / 1073741824.0);
        if (t.equals(lastText)) return;
        lastText = t;
        if (added) tv.setText(t);
    }
}
