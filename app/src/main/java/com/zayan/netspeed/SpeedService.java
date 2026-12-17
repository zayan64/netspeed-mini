package com.zayan.netspeed;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Icon;
import android.net.TrafficStats;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

public final class SpeedService extends Service {
    private static final String CHANNEL_ID = "speed_channel";
    private static final int NOTIF_ID = 1;
    private static final int ICON_SIZE = 96;

    public static volatile boolean isRunning = false;

    private NotificationManager nm;
    private Notification.Builder builder;
    private Handler handler;

    private Bitmap bitmap;
    private Canvas canvas;
    private Paint valuePaint;
    private Paint unitPaint;
    private Paint arrowPaint;
    private Path arrowPath;

    private long lastRxBytes;
    private long lastTimeMs;
    private String lastKey = "";
    private boolean screenReceiverRegistered = false;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateSpeed();
            handler.postDelayed(this, 1000L);
        }
    };

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                handler.removeCallbacks(tick);
            } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                resetSample();
                handler.removeCallbacks(tick);
                handler.post(tick);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        nm = getSystemService(NotificationManager.class);
        handler = new Handler(Looper.getMainLooper());

        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "Download Speed", NotificationManager.IMPORTANCE_LOW);
        channel.setShowBadge(false);
        channel.setSound(null, null);
        channel.enableVibration(false);
        nm.createNotificationChannel(channel);

        bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);

        valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        valuePaint.setColor(Color.WHITE);
        valuePaint.setTypeface(Typeface.DEFAULT_BOLD);
        valuePaint.setTextAlign(Paint.Align.CENTER);

        unitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        unitPaint.setColor(Color.WHITE);
        unitPaint.setTypeface(Typeface.DEFAULT_BOLD);
        unitPaint.setTextAlign(Paint.Align.CENTER);
        unitPaint.setTextSize(30f);

        arrowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        arrowPaint.setColor(Color.WHITE);
        arrowPaint.setStyle(Paint.Style.FILL);
        arrowPath = new Path();

        Intent openApp = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, openApp, PendingIntent.FLAG_IMMUTABLE);

        builder = new Notification.Builder(this, CHANNEL_ID)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setContentIntent(pi)
                .setContentTitle("Download Speed")
                .setContentText("0 KB/s");

        drawIcon("0", "KB/s");
        builder.setSmallIcon(Icon.createWithBitmap(bitmap));

        startForeground(NOTIF_ID, builder.build(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        isRunning = true;

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        registerReceiver(screenReceiver, filter);
        screenReceiverRegistered = true;

        resetSample();
        PowerManager pm = getSystemService(PowerManager.class);
        if (pm == null || pm.isInteractive()) {
            handler.postDelayed(tick, 1000L);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        handler.removeCallbacks(tick);
        if (screenReceiverRegistered) {
            unregisterReceiver(screenReceiver);
            screenReceiverRegistered = false;
        }
        if (bitmap != null) {
            bitmap.recycle();
            bitmap = null;
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void resetSample() {
        lastRxBytes = TrafficStats.getTotalRxBytes();
        lastTimeMs = SystemClock.elapsedRealtime();
        lastKey = "";
    }

    private void updateSpeed() {
        long nowBytes = TrafficStats.getTotalRxBytes();
        long nowMs = SystemClock.elapsedRealtime();
        long elapsedMs = nowMs - lastTimeMs;
        if (elapsedMs <= 0L) return;

        long deltaBytes = nowBytes - lastRxBytes;
        if (deltaBytes < 0L) deltaBytes = 0L;
        lastRxBytes = nowBytes;
        lastTimeMs = nowMs;

        long bps = (deltaBytes * 1000L) / elapsedMs;

        String val;
        String unit;
        if (bps < 1024L) {
            val = String.valueOf(bps);
            unit = "B/s";
        } else if (bps < 1048576L) {
            long kb = bps / 1024L;
            val = String.valueOf(kb);
            unit = "KB/s";
        } else if (bps < 1073741824L) {
            double mb = bps / 1048576.0;
            val = mb >= 100.0 ? String.valueOf((long) mb)
                    : String.format(java.util.Locale.US, "%.1f", mb);
            unit = "MB/s";
        } else {
            double gb = bps / 1073741824.0;
            val = String.format(java.util.Locale.US, "%.1f", gb);
            unit = "GB/s";
        }

        String key = val + unit;
        if (key.equals(lastKey)) return;
        lastKey = key;

        drawIcon(val, unit);
        builder.setSmallIcon(Icon.createWithBitmap(bitmap))
               .setContentText("↓ " + val + " " + unit);
        nm.notify(NOTIF_ID, builder.build());
    }

    private void drawIcon(String val, String unit) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
        int len = val.length();
        float ts = len == 1 ? 80f : (len == 2 ? 60f : (len == 3 ? 42f : 32f));
        float by = len == 1 ? 77f : (len == 2 ? 70f : (len == 3 ? 63f : 60f));
        valuePaint.setTextSize(ts);
        canvas.drawText(val, 31f, by, valuePaint);

        arrowPath.reset();
        arrowPath.moveTo(76f, 10f);
        arrowPath.lineTo(82f, 10f);
        arrowPath.lineTo(82f, 24f);
        arrowPath.lineTo(88f, 24f);
        arrowPath.lineTo(79f, 37f);
        arrowPath.lineTo(70f, 24f);
        arrowPath.lineTo(76f, 24f);
        arrowPath.close();
        canvas.drawPath(arrowPath, arrowPaint);

        unitPaint.setTextSize(22f);
        int s = unit.indexOf('/');
        canvas.drawText(s > 0 ? unit.substring(0, s) : unit, 79f, 61f, unitPaint);
        canvas.drawText("/s", 79f, 83f, unitPaint);
    }
}
