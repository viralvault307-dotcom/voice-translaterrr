package com.example.soundtest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.TextView;

import com.google.mlkit.common.model.DownloadConditions;
import com.google.mlkit.nl.translate.TranslateLanguage;
import com.google.mlkit.nl.translate.Translation;
import com.google.mlkit.nl.translate.Translator;
import com.google.mlkit.nl.translate.TranslatorOptions;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class CaptureService extends Service {
    static volatile String status = "Start dabayein";

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private MediaProjection projection;
    private Translator translator;
    private TextView subtitle;
    private TextToSpeech voice;
    private volatile boolean voiceReady;
    private final AtomicInteger waiting = new AtomicInteger();

    @Override
    public int onStartCommand(Intent intent, int flags, int id) {
        if (running || intent == null) return START_NOT_STICKY;

        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel("c", "Voice Translator", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, "c")
                .setContentTitle("Translator chal raha hai")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .build();
        startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);

        try {
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(intent.getIntExtra("code", 0),
                            (Intent) intent.getParcelableExtra("data"));
            running = true;
            showOverlay();

            String target = "en".equals(intent.getStringExtra("lang"))
                    ? TranslateLanguage.ENGLISH : TranslateLanguage.HINDI;
            startVoice("en".equals(intent.getStringExtra("lang"))
                    ? Locale.US : new Locale("hi", "IN"));

            translator = Translation.getClient(new TranslatorOptions.Builder()
                    .setSourceLanguage(TranslateLanguage.JAPANESE)
                    .setTargetLanguage(target)
                    .build());

            show("Translation model download ho raha hai (pehli baar internet chahiye)...");
            translator.downloadModelIfNeeded(new DownloadConditions.Builder().build())
                    .addOnSuccessListener(v -> {
                        if (running) new Thread(this::listen).start();
                    })
                    .addOnFailureListener(e -> show("Download error: " + e.getMessage()));
        } catch (Exception e) {
            status = "Error: " + e.getMessage();
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void listen() {
        AudioRecord record = null;
        try {
            show("Japanese model load ho raha hai...");
            File folder = new File(getFilesDir(), "model-ja");
            File done = new File(getFilesDir(), "model-ja.done");
            if (!done.exists()) {
                copyAssets("model-ja", folder);
                if (!done.createNewFile()) throw new IOException("Model copy fail");
            }

            try (Model model = new Model(folder.getAbsolutePath());
                 Recognizer recognizer = new Recognizer(model, 16000f)) {
                if (!running) return;

                AudioPlaybackCaptureConfiguration config =
                        new AudioPlaybackCaptureConfiguration.Builder(projection)
                                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                                .build();
                record = new AudioRecord.Builder()
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(16000)
                                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                                .build())
                        .setAudioPlaybackCaptureConfig(config)
                        .setBufferSizeInBytes(64000)
                        .build();
                record.startRecording();
                show("Ready. Ab video play karein.");

                short[] buffer = new short[4000];
                int samples = 0;
                while (running) {
                    int count = record.read(buffer, 0, buffer.length);
                    if (count < 0) throw new IOException("Audio read error " + count);
                    samples += count;
                    String json = null;
                    if (recognizer.acceptWaveForm(buffer, count)) {
                        json = recognizer.getResult();
                    } else if (samples > 16000 * 6) {
                        // lambi baat ko 6 second par kaat do, taaki subtitle late na ho
                        json = recognizer.getFinalResult();
                    }
                    if (json != null) {
                        samples = 0;
                        translate(new JSONObject(json).optString("text").replace(" ", ""));
                    }
                }
            }
        } catch (Throwable e) {
            show("Error: " + e.getMessage());
        } finally {
            if (record != null) record.release();
        }
    }

    private void translate(String japanese) {
        if (japanese.isEmpty()) return;
        main.post(() -> {
            if (!running) return;
            translator.translate(japanese)
                    .addOnSuccessListener(result -> {
                        show(result);
                        speak(result);
                    })
                    .addOnFailureListener(e -> show("Error: " + e.getMessage()));
        });
    }

    private void startVoice(Locale locale) {
        voice = new TextToSpeech(this, state -> {
            if (state != TextToSpeech.SUCCESS || voice == null) return;
            if (voice.setLanguage(locale) < 0) return;
            // ASSISTANT usage capture nahi hota, isliye app apni hi aawaz dobara nahi sunta
            voice.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            voice.setSpeechRate(1.2f);
            voice.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                public void onStart(String id) { }
                public void onDone(String id) { waiting.decrementAndGet(); }
                public void onError(String id) { waiting.decrementAndGet(); }
            });
            voiceReady = true;
        });
    }

    private void speak(String sentence) {
        if (!running) return;
        if (!voiceReady) {
            show(sentence + "\n(Is bhasha ki voice phone mein nahi mili)");
            return;
        }
        int mode = TextToSpeech.QUEUE_ADD;
        if (waiting.get() >= 2) {
            // peeche reh gaye to purani lines chhod do
            mode = TextToSpeech.QUEUE_FLUSH;
            waiting.set(0);
        }
        waiting.incrementAndGet();
        voice.speak(sentence, mode, null, String.valueOf(System.nanoTime()));
    }

    private void copyAssets(String path, File target) throws IOException {
        String[] children = getAssets().list(path);
        if (children == null || children.length == 0) {
            try (InputStream in = getAssets().open(path);
                 OutputStream out = new FileOutputStream(target)) {
                byte[] data = new byte[65536];
                int length;
                while ((length = in.read(data)) > 0) out.write(data, 0, length);
            }
            return;
        }
        if (!target.isDirectory() && !target.mkdirs()) throw new IOException("Folder nahi bana");
        for (String child : children) {
            copyAssets(path + "/" + child, new File(target, child));
        }
    }

    private void showOverlay() {
        subtitle = new TextView(this);
        subtitle.setTextColor(Color.WHITE);
        subtitle.setBackgroundColor(Color.BLACK);
        subtitle.setTextSize(18);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(24, 16, 24, 16);

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.BOTTOM;
        p.y = 160;
        p.alpha = 0.8f;
        getSystemService(WindowManager.class).addView(subtitle, p);
    }

    private void show(String message) {
        main.post(() -> {
            if (!running || subtitle == null) return;
            status = message;
            subtitle.setText(message);
        });
    }

    @Override
    public void onDestroy() {
        running = false;
        if (subtitle != null) getSystemService(WindowManager.class).removeView(subtitle);
        subtitle = null;
        if (translator != null) translator.close();
        if (voice != null) voice.shutdown();
        voice = null;
        voiceReady = false;
        if (projection != null) projection.stop();
        if (!status.startsWith("Error")) status = "Band ho gaya";
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
