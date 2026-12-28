package com.example.soundtest;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView text;
    private String language = "hi";

    private final Runnable refresh = new Runnable() {
        public void run() {
            text.setText(CaptureService.status);
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) language = b.getString("lang", "hi");
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 96, 48, 48);

        addButton(layout, "Start: Japanese to Hindi", () -> { language = "hi"; begin(); });
        addButton(layout, "Start: Japanese to English", () -> { language = "en"; begin(); });
        addButton(layout, "Stop", () -> stopService(new Intent(this, CaptureService.class)));

        text = new TextView(this);
        text.setTextSize(20);
        layout.addView(text);
        setContentView(layout);
        handler.post(refresh);
    }

    private void addButton(LinearLayout layout, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        layout.addView(button);
    }

    private void begin() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            CaptureService.status = "'Display over other apps' permission on karein, phir wapas aakar Start dabayein.";
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            return;
        }
        stopService(new Intent(this, CaptureService.class));
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        startActivityForResult(m.createScreenCaptureIntent(), 2);
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == 1 && results.length > 0
                && results[0] == PackageManager.PERMISSION_GRANTED) {
            begin();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 2 && result == RESULT_OK) {
            Intent i = new Intent(this, CaptureService.class);
            i.putExtra("code", result);
            i.putExtra("data", data);
            i.putExtra("lang", language);
            startForegroundService(i);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("lang", language);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refresh);
        super.onDestroy();
    }
}
