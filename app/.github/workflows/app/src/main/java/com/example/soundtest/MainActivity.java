package com.example.soundtest;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.projection.MediaProjectionManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView text;

    private final Runnable refresh = new Runnable() {
        public void run() {
            text.setText(CaptureService.status
                    + "\n\nSound wale seconds: " + CaptureService.soundSeconds);
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 96, 48, 48);

        Button start = new Button(this);
        start.setText("Start test");
        start.setOnClickListener(v -> begin());

        Button stop = new Button(this);
        stop.setText("Stop");
        stop.setOnClickListener(v -> stopService(new Intent(this, CaptureService.class)));

        text = new TextView(this);
        text.setTextSize(20);

        layout.addView(start);
        layout.addView(stop);
        layout.addView(text);
        setContentView(layout);
        handler.post(refresh);
    }

    private void begin() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            return;
        }
        MediaProjectionManager m = getSystemService(MediaProjectionManager.class);
        startActivityForResult(m.createScreenCaptureIntent(), 2);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 2 && result == RESULT_OK) {
            Intent i = new Intent(this, CaptureService.class);
            i.putExtra("code", result);
            i.putExtra("data", data);
            startForegroundService(i);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(refresh);
        super.onDestroy();
    }
}
