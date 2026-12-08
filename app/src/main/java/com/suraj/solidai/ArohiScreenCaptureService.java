package com.suraj.solidai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.view.WindowManager;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;

public class ArohiScreenCaptureService extends Service {
    public static final String ACTION_START = "com.suraj.solidai.START_SCREEN_CAPTURE";
    public static final String EXTRA_RESULT_CODE = "projection_result_code";
    public static final String EXTRA_RESULT_DATA = "projection_result_data";
    public static final String EXTRA_PROMPT = "vision_prompt";
    public static final String EXTRA_TOKEN = "device_token";
    private static final String CHANNEL = "arohi_screen_capture";
    private static final int NOTIFICATION_ID = 9301;

    private MediaProjection projection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private HandlerThread captureThread;
    private Handler captureHandler;
    private boolean imageHandled = false;
    private final MediaProjection.Callback projectionCallback = new MediaProjection.Callback() {
        @Override public void onStop() {
            projection = null;
            cleanup();
            stopForeground(true);
            stopSelf();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL, "Arohi screen analysis", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Visible notification while one user-approved screen image is analyzed.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || !ACTION_START.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification notification = builder.setContentTitle("Arohi स्क्रीन विश्लेषण")
                .setContentText("आपकी अनुमति से एक स्क्रीन तस्वीर का विश्लेषण हो रहा है।")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .setOngoing(true).build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }

        int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0);
        Intent resultData = getIntentExtra(intent, EXTRA_RESULT_DATA);
        String prompt = intent.getStringExtra(EXTRA_PROMPT);
        String token = intent.getStringExtra(EXTRA_TOKEN);
        if (resultCode == 0 || resultData == null || token == null || token.isEmpty()) {
            notifyResult("स्क्रीन अनुमति या paired device जानकारी उपलब्ध नहीं है।");
            stopSelf();
            return START_NOT_STICKY;
        }
        startOneShotCapture(resultCode, resultData, prompt, token);
        return START_NOT_STICKY;
    }

    private Intent getIntentExtra(Intent intent, String key) {
        if (Build.VERSION.SDK_INT >= 33) return intent.getParcelableExtra(key, Intent.class);
        //noinspection deprecation
        return intent.getParcelableExtra(key);
    }

    private void startOneShotCapture(int resultCode, Intent resultData, String prompt, String token) {
        try {
            MediaProjectionManager manager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            projection = manager.getMediaProjection(resultCode, resultData);
            if (projection == null) throw new IllegalStateException("Android ने screen projection शुरू नहीं किया।");
            captureThread = new HandlerThread("ArohiScreenFrame");
            captureThread.start();
            captureHandler = new Handler(captureThread.getLooper());

            DisplayMetrics metrics = new DisplayMetrics();
            WindowManager windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
            if (Build.VERSION.SDK_INT >= 30) {
                android.view.WindowMetrics windowMetrics = windowManager.getMaximumWindowMetrics();
                android.graphics.Rect bounds = windowMetrics.getBounds();
                metrics.widthPixels = bounds.width();
                metrics.heightPixels = bounds.height();
                metrics.densityDpi = getResources().getDisplayMetrics().densityDpi;
            } else {
                //noinspection deprecation
                windowManager.getDefaultDisplay().getRealMetrics(metrics);
            }
            int width = Math.max(1, metrics.widthPixels);
            int height = Math.max(1, metrics.heightPixels);
            imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
            projection.registerCallback(projectionCallback, captureHandler);
            imageReader.setOnImageAvailableListener(reader -> {
                if (imageHandled) return;
                Image image = null;
                try {
                    image = reader.acquireLatestImage();
                    if (image == null) return;
                    imageHandled = true;
                    Bitmap bitmap = imageToBitmap(image);
                    ByteArrayOutputStream output = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 78, output);
                    bitmap.recycle();
                    byte[] bytes = output.toByteArray();
                    if (bytes.length == 0 || bytes.length > 4_000_000) {
                        notifyResult("स्क्रीन तस्वीर सुरक्षित 4 MB सीमा से बड़ी है।");
                    } else {
                        String answer = sendVisionImage(bytes, prompt, token);
                        notifyResult(answer);
                    }
                } catch (Exception error) {
                    notifyResult("स्क्रीन विश्लेषण पूरा नहीं हुआ: " + safeMessage(error));
                } finally {
                    if (image != null) image.close();
                    stopCapture();
                }
            }, captureHandler);
            virtualDisplay = projection.createVirtualDisplay(
                    "ArohiOneShotScreen", width, height, metrics.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(), null, captureHandler);
            if (virtualDisplay == null) throw new IllegalStateException("Screen capture display नहीं बन पाया।");
        } catch (Exception error) {
            notifyResult("स्क्रीन कैप्चर शुरू नहीं हो सका: " + safeMessage(error));
            stopCapture();
        }
    }

    private Bitmap imageToBitmap(Image image) {
        Image.Plane plane = image.getPlanes()[0];
        ByteBuffer buffer = plane.getBuffer();
        int pixelStride = plane.getPixelStride();
        int rowStride = plane.getRowStride();
        int rowPadding = rowStride - pixelStride * image.getWidth();
        Bitmap padded = Bitmap.createBitmap(
                image.getWidth() + rowPadding / pixelStride,
                image.getHeight(), Bitmap.Config.ARGB_8888);
        buffer.rewind();
        padded.copyPixelsFromBuffer(buffer);
        Bitmap cropped = Bitmap.createBitmap(padded, 0, 0, image.getWidth(), image.getHeight());
        padded.recycle();
        return cropped;
    }

    private String sendVisionImage(byte[] bytes, String prompt, String token) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(
                    "https://solid-ai-api.surajstarff.workers.dev/api/vision").openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(45000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            JSONObject payload = new JSONObject();
            payload.put("consent", true);
            payload.put("mimeType", "image/jpeg");
            payload.put("imageBase64", Base64.encodeToString(bytes, Base64.NO_WRAP));
            payload.put("prompt", prompt == null ? "इस स्क्रीन पर क्या दिखाई दे रहा है?" : prompt);
            try (OutputStream stream = connection.getOutputStream()) {
                stream.write(payload.toString().getBytes("UTF-8"));
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300
                    ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new Exception("Vision server से जवाब नहीं मिला।");
            StringBuilder responseText = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) responseText.append(line);
            }
            JSONObject response = new JSONObject(responseText.toString());
            if (status < 200 || status >= 300 || !response.optBoolean("ok", false)) {
                throw new Exception(response.optString("error", "Vision request असफल रही।"));
            }
            return response.optString("reply", "स्क्रीन विश्लेषण पूरा हुआ।");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void notifyResult(String message) {
        Intent result = new Intent("com.suraj.solidai.SCREEN_VISION_RESULT");
        result.setPackage(getPackageName());
        result.putExtra("reply", message);
        sendBroadcast(result);
    }

    private String safeMessage(Exception error) {
        String value = error.getMessage();
        return value == null ? "अज्ञात त्रुटि" : value;
    }

    private void stopCapture() {
        cleanup();
        stopForeground(true);
        stopSelf();
    }

    private void cleanup() {
        if (virtualDisplay != null) { virtualDisplay.release(); virtualDisplay = null; }
        if (imageReader != null) { imageReader.setOnImageAvailableListener(null, null); imageReader.close(); imageReader = null; }
        if (projection != null) {
            MediaProjection activeProjection = projection;
            projection = null;
            activeProjection.unregisterCallback(projectionCallback);
            activeProjection.stop();
        }
        if (captureThread != null) { captureThread.quitSafely(); captureThread = null; captureHandler = null; }
    }

    @Override public void onDestroy() {
        cleanup();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
