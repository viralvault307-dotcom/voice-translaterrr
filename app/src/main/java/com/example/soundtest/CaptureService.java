package com.example.soundtest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.IBinder;

public class CaptureService extends Service {
    static volatile String status = "Start test dabayein";
    static volatile int soundSeconds = 0;
    private volatile boolean running;
    private MediaProjection projection;
    private Thread thread;

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (running || intent == null) return START_NOT_STICKY;

        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("c", "Sound Test", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "c")
                .setContentTitle("Sound test chal raha hai")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);

        try {
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(intent.getIntExtra("code", 0),
                            (Intent) intent.getParcelableExtra("data"));

            AudioPlaybackCaptureConfiguration config =
                    new AudioPlaybackCaptureConfiguration.Builder(projection)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                            .addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                            .build();

            AudioRecord record = new AudioRecord.Builder()
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(16000)
                            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                            .build())
                    .setAudioPlaybackCaptureConfig(config)
                    .build();

            running = true;
            soundSeconds = 0;
            status = "Chal raha hai. Ab video play karein.";
            record.startRecording();

            thread = new Thread(() -> {
                short[] buffer = new short[16000];
                while (running) {
                    int count = record.read(buffer, 0, buffer.length);
                    for (int i = 0; i < count; i++) {
                        if (Math.abs(buffer[i]) > 500) {
                            soundSeconds++;
                            break;
                        }
                    }
                }
                record.stop();
                record.release();
            });
            thread.start();
        } catch (Exception e) {
            status = "Error: " + e.getMessage();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        if (projection != null) projection.stop();
        if (!status.startsWith("Error")) status = "Test band ho gaya";
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
