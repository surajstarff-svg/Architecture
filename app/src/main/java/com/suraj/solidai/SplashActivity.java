package com.suraj.solidai;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

        handler.postDelayed(() -> {
            startActivity(new Intent(SplashActivity.this, MainActivity.class));
            finish();
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
        }, 1200);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}