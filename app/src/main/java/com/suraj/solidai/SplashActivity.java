package com.suraj.solidai;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Branded launch screen shown before the main Solid AI app. */
public class SplashActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioTrack startupChime;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        getWindow().setStatusBarColor(Color.rgb(16, 13, 37));
        getWindow().setNavigationBarColor(Color.rgb(16, 13, 37));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(16, 13, 37));

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);

        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.solid_ai_logo);
        logo.setContentDescription("Solid AI logo");
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable border = new GradientDrawable();
        border.setColor(Color.TRANSPARENT);
        border.setCornerRadius(dp(30));
        border.setStroke(dp(1), Color.rgb(169, 137, 67));
        logo.setBackground(border);
        logo.setClipToOutline(true);
        logo.setElevation(dp(14));

        LinearLayout.LayoutParams logoParams =
                new LinearLayout.LayoutParams(dp(190), dp(190));
        logoParams.gravity = Gravity.CENTER;
        content.addView(logo, logoParams);

        TextView brand = new TextView(this);
        brand.setText("SOLID AI");
        brand.setTextColor(Color.rgb(255, 224, 151));
        brand.setTextSize(23);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setLetterSpacing(0.18f);
        brand.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams brandParams =
                new LinearLayout.LayoutParams(-2, -2);
        brandParams.topMargin = dp(22);
        content.addView(brand, brandParams);

        TextView tagline = new TextView(this);
        tagline.setText("आपका AI मैनेजर");
        tagline.setTextColor(Color.rgb(218, 207, 180));
        tagline.setTextSize(14);
        tagline.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams taglineParams =
                new LinearLayout.LayoutParams(-2, -2);
        taglineParams.topMargin = dp(7);
        content.addView(tagline, taglineParams);

        FrameLayout.LayoutParams contentParams =
                new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER);
        root.addView(content, contentParams);
        setContentView(root);
        playStartupChime();

        handler.postDelayed(() -> {
            startActivity(new Intent(SplashActivity.this, MainActivity.class));
            finish();
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }, 1550);
    }


    /** A short, soft two-note synthesized chime; no external audio file or network needed. */
    private void playStartupChime() {
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager == null
                || audioManager.getRingerMode() == AudioManager.RINGER_MODE_SILENT
                || audioManager.getRingerMode() == AudioManager.RINGER_MODE_VIBRATE
                || audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            return;
        }

        final int sampleRate = 22050;
        final int firstNoteSamples = 5200;
        final int secondNoteSamples = 7800;
        final int totalSamples = firstNoteSamples + secondNoteSamples;
        short[] samples = new short[totalSamples];

        for (int i = 0; i < totalSamples; i++) {
            double localTime;
            double frequency;
            double duration;
            if (i < firstNoteSamples) {
                localTime = i / (double) sampleRate;
                frequency = 659.25; // E5
                duration = firstNoteSamples / (double) sampleRate;
            } else {
                localTime = (i - firstNoteSamples) / (double) sampleRate;
                frequency = 880.00; // A5
                duration = secondNoteSamples / (double) sampleRate;
            }

            double attack = Math.min(1.0, localTime / 0.025);
            double release = Math.min(1.0, (duration - localTime) / 0.12);
            double envelope = Math.max(0.0, Math.min(attack, release));
            double fundamental = Math.sin(2.0 * Math.PI * frequency * localTime);
            double overtone = 0.22 * Math.sin(2.0 * Math.PI * frequency * 2.0 * localTime);
            double value = (fundamental + overtone) * envelope * 0.105;
            samples[i] = (short) (value * Short.MAX_VALUE);
        }

        try {
            startupChime = new AudioTrack(
                    AudioManager.STREAM_MUSIC,
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    samples.length * 2,
                    AudioTrack.MODE_STATIC);
            startupChime.setStereoVolume(0.42f, 0.42f);
            startupChime.write(samples, 0, samples.length);
            startupChime.play();
            handler.postDelayed(this::releaseStartupChime, 1000);
        } catch (Exception ignored) {
            releaseStartupChime();
        }
    }

    private void releaseStartupChime() {
        if (startupChime != null) {
            try {
                if (startupChime.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    startupChime.stop();
                }
            } catch (IllegalStateException ignored) {
                // The sound may already have completed.
            }
            startupChime.release();
            startupChime = null;
        }
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        releaseStartupChime();
        super.onDestroy();
    }
}