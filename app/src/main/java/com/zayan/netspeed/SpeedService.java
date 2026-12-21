package com.zayan.netspeed;
import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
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
    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private TextView tv;
    private Handler h;
    private long lastRx, lastMs;
    private String lastText = "";
    private boolean added = false;

    private final Runnable tick = new Runnable() {
        @Override public void run() { update(); h.postDelayed(this, 1000L); }
    };
    private final BroadcastReceiver sr = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                h.removeCallbacks(tick);
                if (tv != null) tv.setVisibility(View.GONE);
            } else if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                if (tv != null) tv.setVisibility(View.VISIBLE);
                reset(); h.removeCallbacks(tick); h.post(tick);
            }
        }
    };
    @Override public void onCreate() {
        super.onCreate();
        h = new Handler(Looper.getMainLooper());
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CH, "NetSpeed",
                NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false); ch.setSound(null, null); ch.enableVibration(false);
        nm.createNotificationChannel(ch);
        PendingIntent pi = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CH)
                .setSmallIcon(R.drawable.ic_launcher).setOngoing(true)
                .setShowWhen(false).setContentIntent(pi)
                .setContentTitle("NetSpeed running").build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);

        wm = getSystemService(WindowManager.class);
        tv = new TextView(this);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setShadowLayer(2f, 0f, 1f, 0xAA000000);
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
        lp.y = 0;
        if (Settings.canDrawOverlays(this)) { wm.addView(tv, lp); added = true; }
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
        h.removeCallbacks(tick); unregisterReceiver(sr);
        if (added && tv != null) { wm.removeView(tv); added = false; }
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent i) { return null; }
    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    private void reset() {
        lastRx = TrafficStats.getTotalRxBytes();
        lastMs = SystemClock.elapsedRealtime(); lastText = "";
    }
    private void update() {
        long rx = TrafficStats.getTotalRxBytes(), ms = SystemClock.elapsedRealtime();
        long dt = ms - lastMs; if (dt <= 0L) return;
        long d = Math.max(0L, rx - lastRx); lastRx = rx; lastMs = ms;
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
