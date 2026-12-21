package com.zayan.netspeed;
import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.widget.*;

public final class MainActivity extends Activity {
    static final String PREFS = "prefs", KEY_AUTO_START = "auto_start", KEY_X = "offset_x_dp";
    private TextView status;
    private Button btn;
    private SharedPreferences sp;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        int p = (int) (24 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p, p, p);
        TextView title = new TextView(this);
        title.setText("NetSpeed v" + ver());
        title.setTextSize(20f); title.setGravity(Gravity.CENTER);
        status = new TextView(this);
        status.setTextSize(15f); status.setGravity(Gravity.CENTER);
        status.setPadding(0, p / 2, 0, p);
        btn = new Button(this); btn.setOnClickListener(v -> toggle());
        LinearLayout pos = new LinearLayout(this);
        pos.setGravity(Gravity.CENTER);
        pos.setPadding(0, p / 2, 0, 0);
        Button left = new Button(this); left.setText("◀");
        Button right = new Button(this); right.setText("▶");
        left.setOnClickListener(v -> nudge(-12));
        right.setOnClickListener(v -> nudge(12));
        pos.addView(left); pos.addView(right);
        CheckBox cb = new CheckBox(this);
        cb.setText("Start on boot");
        cb.setChecked(sp.getBoolean(KEY_AUTO_START, true));
        cb.setOnCheckedChangeListener((x, on) -> sp.edit().putBoolean(KEY_AUTO_START, on).apply());
        root.addView(title); root.addView(status); root.addView(btn);
        root.addView(pos); root.addView(cb);
        setContentView(root);
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    private void nudge(int dx) {
        int nx = Math.max(0, Math.min(360, sp.getInt(KEY_X, 58) + dx));
        sp.edit().putInt(KEY_X, nx).apply();
        if (active()) startForegroundService(new Intent(this, SpeedService.class)
                .putExtra(SpeedService.EXTRA_X, nx));
    }
    private void toggle() {
        if (active()) {
            stopService(new Intent(this, SpeedService.class));
            status.postDelayed(this::refresh, 200L); return;
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName()))); return;
        }
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100); return;
        }
        startForegroundService(new Intent(this, SpeedService.class)
                .putExtra(SpeedService.EXTRA_X, sp.getInt(KEY_X, 58)));
        status.postDelayed(this::refresh, 300L);
    }
    private boolean active() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        return nm != null && nm.getActiveNotifications().length > 0;
    }
    private void refresh() {
        boolean on = active();
        status.setText(on ? "Status: Running" : "Status: Stopped");
        btn.setText(on ? "Stop" : "Start");
    }
    private String ver() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Exception e) { return "1.8"; }
    }
}
