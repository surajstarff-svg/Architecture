package com.suraj.solidai;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ArohiVoiceService extends Service implements TextToSpeech.OnInitListener {
    private static final String CHANNEL_ID = "arohi_voice_service";
    private static final int NOTIFICATION_ID = 741;
    private static final String API_URL = "https://solid-ai-api.surajstarff.workers.dev/api/chat";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean active = false;
    private boolean waitingForReply = false;
    private boolean awaitingCommand = false;
    private JSONArray history = new JSONArray();

    @Override public void onCreate() {
        super.onCreate();
        createChannel();
        tts = new TextToSpeech(this, this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (getSharedPreferences("solid_memory", MODE_PRIVATE).getBoolean("arohi_emergency_stop", false)) {
            stopAssistant();
            return START_NOT_STICKY;
        }
        String action = intent == null ? "start" : intent.getAction();
        if ("stop".equals(action)) {
            stopAssistant();
            return START_NOT_STICKY;
        }
        startForeground(NOTIFICATION_ID, buildNotification());
        if (!active) {
            active = true;
            beginListening(500);
        }
        return START_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(CHANNEL_ID, "Arohi voice assistant", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Shows when Arohi is actively listening for its wake phrase.");
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification() {
        Notification.Builder builder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        Intent stopIntent = new Intent(this, ArohiVoiceService.class);
        stopIntent.setAction("stop");
        PendingIntent stopPendingIntent = PendingIntent.getService(
                this, 742, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
        return builder.setContentTitle("Arohi सुन रही है")
                .setContentText("‘आरोही’ बोलकर अपना कमांड दें।")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_media_pause,
                        "सुनना बंद करें",
                        stopPendingIntent
                ).build())
                .build();
    }

    private void beginListening(long delay) {
        if (!active || waitingForReply) return;
        handler.postDelayed(() -> {
            if (!active || waitingForReply) return;
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                speak("इस फोन में आवाज़ पहचान उपलब्ध नहीं है।");
                return;
            }
            try {
                if (recognizer != null) {
                    recognizer.destroy();
                    recognizer = null;
                }
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle params) {}
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rmsdB) {}
                    @Override public void onBufferReceived(byte[] buffer) {}
                    @Override public void onEndOfSpeech() {}
                    @Override public void onError(int error) { beginListening(800); }
                    @Override public void onResults(Bundle results) {
                        ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                        if (matches == null || matches.isEmpty()) { beginListening(350); return; }
                        processRecognized(matches.get(0));
                    }
                    @Override public void onPartialResults(Bundle partialResults) {}
                    @Override public void onEvent(int eventType, Bundle params) {}
                });
                Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                request.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
                request.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN");
                request.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                recognizer.startListening(request);
            } catch (Exception error) {
                beginListening(1200);
            }
        }, delay);
    }

    private void processRecognized(String heard) {
        String text = heard == null ? "" : heard.trim();
        if (awaitingCommand) {
            awaitingCommand = false;
            if (!text.isEmpty()) askAI(text);
            else beginListening(300);
            return;
        }
        String command = text.replaceFirst("(?i)^(आरोही|अरोही|arohi)[,\\s।!:-]*", "").trim();
        if (command.equals(text)) {
            beginListening(250);
            return;
        }
        if (command.isEmpty()) {
            awaitingCommand = true;
            speak("जी, बोलिए।");
            return;
        }
        askAI(command);
    }

    private void askAI(String question) {
        waitingForReply = true;
        network.execute(() -> {
            String answer;
            try {
                answer = sendToAI(question);
            } catch (Exception error) {
                answer = "अभी जवाब नहीं मिल पाया। कृपया फिर से बोलिए।";
            }
            final String response = answer;
            handler.post(() -> speak(response));
        });
    }

    private boolean shouldDelegateToManager(String question) {
        String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
        String[] words = {"बनाओ", "बनाना", "तैयार करो", "लिखो", "ड्राफ्ट", "प्लान बनाओ", "काम बाँटो", "काम करो", "रिसर्च करो", "स्क्रिप्ट", "कैप्शन", "कंटेंट", "आइडिया दो", "विश्लेषण करो", "तुलना करो", "create", "draft", "write", "prepare", "plan", "research", "analyze", "analyse", "summarize", "script", "caption", "content"};
        for (String word : words) if (q.contains(word)) return true;
        return false;
    }

    private JSONObject managerRequest(String path, JSONObject payload, String token) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://solid-ai-api.surajstarff.workers.dev" + path).openConnection();
            c.setRequestMethod("POST"); c.setConnectTimeout(15000); c.setReadTimeout(45000); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            c.setRequestProperty("Authorization", "Bearer " + token);
            try (OutputStream out = c.getOutputStream()) { out.write(payload.toString().getBytes("UTF-8")); }
            int status = c.getResponseCode();
            InputStream in = status >= 200 && status < 300 ? c.getInputStream() : c.getErrorStream();
            if (in == null) throw new Exception("Manager response unavailable");
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, "UTF-8"))) { String line; while ((line = reader.readLine()) != null) body.append(line); }
            JSONObject result = new JSONObject(body.toString());
            if (status < 200 || status >= 300 || !result.optBoolean("ok", false)) throw new Exception(result.optString("error", "Manager request failed"));
            return result;
        } finally { if (c != null) c.disconnect(); }
    }

    private String runManagerForVoice(String question, String token) throws Exception {
        JSONObject plan = managerRequest("/api/manager/plan", new JSONObject().put("goal", question), token);
        String batchId = plan.optString("batch_id", "");
        if (!batchId.matches("mgr_[a-f0-9]{24}")) throw new Exception("Manager batch ID missing");
        JSONObject result = managerRequest("/api/manager/run", new JSONObject().put("batchId", batchId), token);
        JSONArray tasks = result.optJSONArray("tasks");
        int count = tasks == null ? 0 : tasks.length();
        return "जी सर, आपका काम टीम को सौंपा गया। " + count + " टास्क प्रोसेस हुए। आरोही की समीक्षा: " + result.optString("review", "समीक्षा अभी उपलब्ध नहीं है।");
    }

    private String sendToAI(String question) throws Exception {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(API_URL).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(35000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            String deviceToken = getSharedPreferences("solid_memory", MODE_PRIVATE).getString("device_token", "");
            if (!deviceToken.isEmpty()) {
                connection.setRequestProperty("Authorization", "Bearer " + deviceToken);
            }
            if (!deviceToken.isEmpty() && shouldDelegateToManager(question)) {
                return runManagerForVoice(question, deviceToken);
            }
            JSONObject payload = new JSONObject();
            payload.put("message", question);
            payload.put("history", history);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload.toString().getBytes("UTF-8"));
            }
            int status = connection.getResponseCode();
            InputStream stream = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new Exception("No response");
            StringBuilder body = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) body.append(line);
            }
            JSONObject result = new JSONObject(body.toString());
            if (status < 200 || status >= 300 || !result.optBoolean("ok", false)) {
                throw new Exception(result.optString("error", "AI error"));
            }
            String reply = result.optString("reply", "").trim();
            if (reply.isEmpty()) throw new Exception("Empty reply");
            history.put(new JSONObject().put("role", "user").put("text", question));
            history.put(new JSONObject().put("role", "model").put("text", reply));
            while (history.length() > 10) history.remove(0);
            return reply;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void speak(String text) {
        if (!active) return;
        if (ttsReady && tts != null) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "arohi_service_reply");
        } else {
            waitingForReply = false;
            beginListening(1000);
        }
    }

    @Override public void onInit(int status) {
        ttsReady = status == TextToSpeech.SUCCESS;
        if (ttsReady && tts != null) {
            tts.setLanguage(new Locale("hi", "IN"));
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) {
                    if ("arohi_service_reply".equals(id)) {
                        handler.post(() -> {
                            waitingForReply = false;
                            beginListening(350);
                        });
                    }
                }
                @Override public void onError(String id) {
                    waitingForReply = false;
                    beginListening(900);
                }
            });
        }
    }

    private void stopAssistant() {
        active = false;
        waitingForReply = false;
        handler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            recognizer.cancel();
            recognizer.destroy();
            recognizer = null;
        }
        if (tts != null) tts.stop();
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        stopAssistant();
        if (tts != null) tts.shutdown();
        network.shutdownNow();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
