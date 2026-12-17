package com.zayan.netspeed;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int REQ_NOTIF = 100;
    static final String PREFS = "prefs";
    static final String KEY_AUTO_START = "auto_start";

    private TextView statusView;
    private Button toggleBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int pad = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("NetSpeed v" + getVersionName());
        title.setTextSize(20f);
        title.setGravity(Gravity.CENTER);

        statusView = new TextView(this);
        statusView.setTextSize(15f);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(0, pad / 2, 0, pad);

        toggleBtn = new Button(this);
        toggleBtn.setOnClickListener(v -> toggleService());

        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        CheckBox bootCheck = new CheckBox(this);
        bootCheck.setText("Start on boot");
        bootCheck.setChecked(prefs.getBoolean(KEY_AUTO_START, true));
        bootCheck.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean(KEY_AUTO_START, checked).apply());

        LinearLayout.LayoutParams cbParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cbParams.topMargin = pad;

        root.addView(title);
        root.addView(statusView);
        root.addView(toggleBtn);
        root.addView(bootCheck, cbParams);
        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshUi();
    }

    private void toggleService() {
        if (isServiceActive()) {
            stopService(new Intent(this, SpeedService.class));
            statusView.postDelayed(this::refreshUi, 200L);
            return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        startForegroundService(new Intent(this, SpeedService.class));
        statusView.postDelayed(this::refreshUi, 300L);
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        if (req == REQ_NOTIF && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            startForegroundService(new Intent(this, SpeedService.class));
            statusView.postDelayed(this::refreshUi, 300L);
        }
    }

    private void refreshUi() {
        boolean running = isServiceActive();
        statusView.setText(running ? "Status: Running" : "Status: Stopped");
        toggleBtn.setText(running ? "Stop" : "Start");
    }

    private boolean isServiceActive() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        return nm != null && nm.getActiveNotifications().length > 0;
    }

    private String getVersionName() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0.0";
        } catch (Exception e) {
            return "1.0.0";
        }
    }
}
