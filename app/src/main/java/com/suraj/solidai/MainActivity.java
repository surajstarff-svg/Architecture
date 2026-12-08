package com.suraj.solidai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.media.projection.MediaProjectionManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.util.Base64;
import android.provider.MediaStore;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.content.ComponentName;
import android.text.TextUtils;
import java.util.HashSet;
import java.util.Set;
import android.os.Bundle;
import android.os.Build;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.inputmethod.EditorInfo;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Calendar;
import java.util.Locale;
import java.util.TimeZone;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity implements TextToSpeech.OnInitListener {
    private static final int REQ_AUDIO = 41;
    private static final int REQ_NOTIFICATIONS = 42;
    private static final int REQ_VISION_CAMERA = 73;
    private static final int REQ_VISION_SCREEN = 74;
    private BroadcastReceiver screenVisionReceiver;
    private boolean visionAwaitingConsent = false;
    private boolean visionScreenAwaitingConsent = false;
    private String visionPrompt = "इस तस्वीर में क्या दिखाई दे रहा है?";
    private TextView chat;
    private EditText input;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private SharedPreferences prefs;
    private boolean ttsReady = false;
    private boolean lightTheme = false;
    private LinearLayout rootLayout;
    private LinearLayout chatCard;
    private Button themeButton;
    private TextView voiceStatus;
    private Button listenButton;
    private boolean wakeListening = false;
    private static final String AI_API_URL =
        "https://solid-ai-api.surajstarff.workers.dev/api/chat";

private final ExecutorService networkExecutor =
        Executors.newSingleThreadExecutor();

private final Handler mainHandler =
        new Handler(Looper.getMainLooper());

private JSONArray aiHistory = new JSONArray();
private boolean waitingForAI = false;

private Runnable timerRunnable;


    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        registerScreenVisionReceiver();
        prefs = getSharedPreferences("solid_memory", MODE_PRIVATE);
        tts = new TextToSpeech(this, this);
        buildScreen();
        restoreChatState();
        handleVisionLaunchIntent(getIntent());
        if (chat.length() == 0) {
            addLine("Arohi AI", "नमस्ते सर! मैं आपकी AI मैनेजर हूँ। मुझे बुलाने के लिए ‘आरोही’ कहें।");
        }
        setVoiceStatus("वॉइस मोड शुरू करने के लिए 🎙 बटन दबाएँ।");
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleVisionLaunchIntent(intent);
    }

    private void showPersonalSetup() {
        EditText nameInput = new EditText(this);
        nameInput.setSingleLine(true);
        nameInput.setHint("इस डिवाइस पर आपका नाम");
        nameInput.setText(prefs.getString("profile_name", ""));
        new AlertDialog.Builder(this)
                .setTitle("मेरा व्यक्तिगत सेटअप")
                .setMessage("यह प्रोफाइल केवल इसी फोन में सेव होगी। दूसरे व्यक्ति के फोन की सेटिंग, नाम और सुरक्षा नियंत्रण इससे अलग रहेंगे।")
                .setView(nameInput)
                .setPositiveButton("सेव करें", (d, w) -> {
                    String value = nameInput.getText().toString().trim();
                    prefs.edit().putString("profile_name", value).apply();
                    Toast.makeText(this, "इस डिवाइस की प्रोफाइल सेव हो गई।", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("रद्द करें", null)
                .show();
    }

    private void showDevicePairingDialog() {
        EditText tokenInput = new EditText(this);
        tokenInput.setSingleLine(true);
        tokenInput.setHint("वेबसाइट से बनाया गया Android Token");
        tokenInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this)
                .setTitle("Arohi अकाउंट डिवाइस जोड़ें")
                .setMessage("यह Token वेबसाइट पर आपके अपने अकाउंट से बनाया जाता है। इसे केवल अपने फोन में डालें। इससे इसी अकाउंट की निजी क्लाउड मेमोरी जुड़ेगी; किसी दूसरे व्यक्ति का Token इस्तेमाल न करें।")
                .setView(tokenInput)
                .setPositiveButton("सुरक्षित रूप से जोड़ें", (dialog, which) -> {
                    String token = tokenInput.getText().toString().trim();
                    if (token.matches("[a-fA-F0-9]{64}")) {
                        prefs.edit().putString("device_token", token).apply();
                        Toast.makeText(this, "यह डिवाइस आपके Arohi अकाउंट से जुड़ गया।", Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(this, "Token सही प्रारूप में नहीं है। Settings से दोबारा जोड़ें।", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("अभी नहीं", null)
                .show();
    }

    private void showSettingsDialog() {
        String[] items = new String[]{"👑 Owner Security Control", "वॉइस और वेक-वर्ड", "मैनेजर और कर्मचारी", "कंपनी और विभाग", "Employee Test Center", "मेमोरी और ज्ञान", "थीम बदलें", "Owner / Android डिवाइस जोड़ें", "मेरा प्रोफाइल / Personal Setup", "ऐप परमिशन और Accessibility", "Arohi Manager — काम बाँटें", "कैमरा Vision अनुमति (Owner)"};
        new AlertDialog.Builder(this).setTitle("⚙ Arohi Settings").setItems(items, (dialog, which) -> {
            if (which == 0) {
                showOwnerSecurityControl();
            } else if (which == 6) {
                lightTheme = !lightTheme;
                prefs.edit().putBoolean("light_theme", lightTheme).apply();
                applyTheme();
            } else if (which == 7) {
                showDevicePairingDialog();
            } else if (which == 8) {
                showPersonalSetup();
            } else if (which == 10) {
                showArohiManager();
            } else if (which == 11) {
                showVisionOwnerToggle();
            } else {
                if (which == 1) showVoiceSettings();
                else if (which == 2) showTeamManagement();
                else if (which == 3) showCompanyControl();
                else if (which == 4) showEmployeeTestCenter();
                else if (which == 5) showMemoryPanel();
            }
        }).setNegativeButton("बंद करें", null).show();
    }


    private void showVisionOwnerToggle() {
        if (prefs.getString("device_token", "").isEmpty()) {
            reply("पहले अपना Owner Android Token जोड़ें।");
            return;
        }
        networkExecutor.execute(() -> {
            try {
                JSONObject response = ownerApiRequest("/api/admin/features", "GET", null);
                JSONArray features = response.optJSONArray("features");
                boolean enabled = false;
                if (features != null) {
                    for (int i = 0; i < features.length(); i++) {
                        JSONObject item = features.optJSONObject(i);
                        if (item != null && "vision".equals(item.optString("feature_key"))) {
                            enabled = item.optBoolean("enabled", item.optInt("enabled", 0) == 1);
                            break;
                        }
                    }
                }
                final boolean current = enabled;
                mainHandler.post(() -> new AlertDialog.Builder(this)
                        .setTitle("Owner — Vision नियंत्रण")
                        .setMessage("Vision अभी " + (current ? "चालू" : "बंद") + " है।\\n\\nचालू करने से केवल paired device को Vision API उपयोग करने की अनुमति मिलेगी। हर कैमरा तस्वीर से पहले Arohi अलग से हाँ/नहीं पूछेगी। कैमरा ऐप में तस्वीर लेने का नियंत्रण आपके पास रहेगा।")
                        .setPositiveButton(current ? "Vision बंद करें" : "Vision चालू करें", (d, w) -> {
                            networkExecutor.execute(() -> {
                                try {
                                    ownerApiRequest("/api/admin/features", "POST",
                                            new JSONObject().put("key", "vision").put("enabled", !current));
                                    mainHandler.post(() -> Toast.makeText(this,
                                            "Owner Vision अनुमति " + (!current ? "चालू" : "बंद") + " कर दी गई।",
                                            Toast.LENGTH_LONG).show());
                                } catch (Exception error) {
                                    mainHandler.post(() -> Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show());
                                }
                            });
                        })
                        .setNegativeButton("रद्द करें", null).show());
            } catch (Exception error) {
                mainHandler.post(() -> new AlertDialog.Builder(this)
                        .setTitle("Vision स्थिति नहीं मिल सकी")
                        .setMessage(error.getMessage())
                        .setPositiveButton("ठीक है", null).show());
            }
        });
    }

    private void showAppControlSetup() {
        final String[] labels = new String[]{"YouTube", "Instagram", "WhatsApp"};
        final String[] packages = new String[]{"com.google.android.youtube", "com.instagram.android", "com.whatsapp"};
        Set<String> saved = prefs.getStringSet("app_control_selected_packages", new HashSet<>());
        final Set<String> selected = new HashSet<>(saved == null ? new HashSet<>() : saved);
        boolean[] checked = new boolean[packages.length];
        for (int i = 0; i < packages.length; i++) checked[i] = selected.contains(packages[i]);

        ComponentName component = new ComponentName(this, ArohiAppAccessService.class);
        String enabledServices = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean enabled = enabledServices != null && enabledServices.contains(component.flattenToString());
        String status = enabled ? "Accessibility अनुमति सक्रिय है।" : "Accessibility अनुमति अभी बंद है।";
        new AlertDialog.Builder(this)
                .setTitle("ऐप परमिशन और सुरक्षित इंटीग्रेशन")
                .setMessage(status + "\\n\\nकेवल चुने हुए ऐप्स के window-change metadata को देखा जाएगा। स्क्रीन टेक्स्ट नहीं पढ़ा जाएगा और अभी कोई बटन/फॉलो/पोस्ट/मैसेज/खरीद कार्रवाई नहीं की जाएगी।")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    if (isChecked) selected.add(packages[which]);
                    else selected.remove(packages[which]);
                })
                .setPositiveButton("चुने हुए ऐप सेव करें", (dialog, which) -> {
                    prefs.edit().putStringSet("app_control_selected_packages", new HashSet<>(selected)).apply();
                    Toast.makeText(this, "चुने हुए ऐप सेव हो गए।", Toast.LENGTH_LONG).show();
                    showAppControlSetup();
                })
                .setNeutralButton(enabled ? "Accessibility सेटिंग्स" : "अनुमति चालू करने की सेटिंग", (dialog, which) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception e) {
                        Toast.makeText(this, "Android Accessibility Settings नहीं खुल सकीं।", Toast.LENGTH_LONG).show();
                    }
                })
                .setNegativeButton("बंद करें", null)
                .show();
    }

    private JSONObject ownerApiRequest(String path, String method, JSONObject body) throws Exception {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://solid-ai-api.surajstarff.workers.dev" + path);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod(method);
            connection.setConnectTimeout(12000);
            connection.setReadTimeout(15000);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            String token = prefs.getString("device_token", "");
            if (token.isEmpty()) throw new Exception("पहले वेबसाइट से अपना Owner Android Token जोड़ें।");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                connection.setDoOutput(true);
                byte[] bytes = body.toString().getBytes("UTF-8");
                try (OutputStream output = connection.getOutputStream()) {
                    output.write(bytes);
                    output.flush();
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (stream == null) throw new Exception("सर्वर से जवाब नहीं मिला।");
            StringBuilder raw = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) raw.append(line);
            }
            JSONObject result = new JSONObject(raw.toString());
            if (code < 200 || code >= 300 || !result.optBoolean("ok", false)) {
                throw new Exception(result.optString("error", "Owner API अनुरोध पूरा नहीं हुआ।"));
            }
            return result;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private void updateRemoteEmergencyStop(boolean enabled) {
        networkExecutor.execute(() -> {
            try {
                JSONObject body = new JSONObject().put("enabled", enabled);
                ownerApiRequest("/api/admin/emergency-stop", "POST", body);
                prefs.edit().putBoolean("arohi_emergency_stop", enabled).apply();
                mainHandler.post(() -> {
                    if (enabled) {
                        stopService(new Intent(this, ArohiVoiceService.class));
                        wakeListening = false;
                        setVoiceStatus("CEO ने पूरी कंपनी का Emergency Stop सक्रिय किया है।");
                        Toast.makeText(this, "सभी AI अनुरोध और टास्क रोक दिए गए।", Toast.LENGTH_LONG).show();
                    } else {
                        requestNotificationPermissionThenStart();
                        Toast.makeText(this, "CEO नियंत्रण से सिस्टम फिर चालू किया गया।", Toast.LENGTH_LONG).show();
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void activatePermanentPermissions() {
        networkExecutor.execute(() -> {
            try {
                JSONObject body = new JSONObject().put("action", "activate_defaults");
                ownerApiRequest("/api/admin/permissions", "POST", body);
                mainHandler.post(() -> {
                    Toast.makeText(this, "सीमित स्थायी CEO अनुमतियाँ सक्रिय हो गईं।", Toast.LENGTH_LONG).show();
                    showOwnerSecurityControl();
                });
            } catch (Exception e) {
                mainHandler.post(() -> Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show());
            }
        });
    }

    private void showOwnerSecurityControl() {
        String token = prefs.getString("device_token", "");
        if (token.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("CEO अकाउंट जोड़ें")
                    .setMessage("पहले वेबसाइट पर अपने CEO अकाउंट से Android Token बनाएँ और यहाँ जोड़ें। बिना सत्यापित Owner Token के कंपनी नियंत्रण नहीं खुलेंगे।")
                    .setPositiveButton("Token जोड़ें", (d, w) -> showDevicePairingDialog())
                    .setNegativeButton("बंद करें", null)
                    .show();
            return;
        }
        Toast.makeText(this, "CEO नियंत्रण की सुरक्षित स्थिति जाँची जा रही है…", Toast.LENGTH_SHORT).show();
        networkExecutor.execute(() -> {
            try {
                JSONObject session = ownerApiRequest("/api/session", "GET", null);
                if (!session.optBoolean("isAdmin", false)) {
                    throw new Exception("यह अकाउंट कंपनी का CEO अकाउंट नहीं है।");
                }
                JSONObject stop = ownerApiRequest("/api/admin/emergency-stop", "GET", null);
                JSONObject permissions = ownerApiRequest("/api/admin/permissions", "GET", null);
                JSONObject overview = ownerApiRequest("/api/admin/overview", "GET", null);
                mainHandler.post(() -> {
                    boolean stopped = stop.optBoolean("emergencyStop", false);
                    boolean ready = permissions.optBoolean("permanentAuthorizationReady", false);
                    JSONObject stats = overview.optJSONObject("stats");
                    String summary = "👑 CEO / मुख्य मालिक — सत्यापित\\n"
                            + "यूज़र: " + (stats == null ? 0 : stats.optInt("users")) + "  •  AI कर्मचारी: " + (stats == null ? 0 : stats.optInt("employees")) + "\\n"
                            + "चल रहे टास्क: " + (stats == null ? 0 : stats.optInt("activeTasks")) + "  •  लंबित मंजूरी: " + (stats == null ? 0 : stats.optInt("pendingApprovals")) + "\\n\\n"
                            + "कंपनी सुरक्षा: " + (stopped ? "Emergency Stop सक्रिय" : "सामान्य स्थिति") + "\\n"
                            + "स्थायी सीमित अनुमतियाँ: " + (ready ? "सक्रिय" : "अभी सेट नहीं") + "\\n\\n"
                            + "स्थायी अनुमति में केवल सीमित AI टेक्स्ट टास्क और कर्मचारी डेलीगेशन शामिल हैं। बाहरी पोस्ट, संदेश, खरीदारी, डिलीट या दूसरे यूज़र का निजी डेटा शामिल नहीं है।";
                    AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                            .setTitle("👑 CEO डैशबोर्ड और सुरक्षा")
                            .setMessage(summary)
                            .setNegativeButton("बंद करें", null);
                    dialog.setPositiveButton(stopped ? "कंपनी फिर चालू करें" : "पूरी कंपनी रोकें", (d, w) -> updateRemoteEmergencyStop(!stopped));
                    if (!ready) {
                        dialog.setNeutralButton("स्थायी अनुमतियाँ सक्रिय करें", (d, w) -> activatePermanentPermissions());
                    } else {
                        dialog.setNeutralButton("अनुमति विवरण", (d, w) -> {
                            StringBuilder details = new StringBuilder("CEO की स्थायी अनुमति सूची\\n\\n");
                            JSONArray grants = permissions.optJSONArray("grants");
                            if (grants != null) {
                                for (int i = 0; i < grants.length(); i++) {
                                    JSONObject grant = grants.optJSONObject(i);
                                    if (grant != null) details.append("• ").append(grant.optString("permission_key")).append(grant.isNull("revoked_at") ? " — सक्रिय" : " — बंद").append("\\n");
                                }
                            }
                            details.append("\\nकिसी अनुमति को बंद या बदलने के लिए वेबसाइट का CEO Permission Center खोलें।");
                            new AlertDialog.Builder(this).setTitle("स्थायी अनुमतियाँ").setMessage(details.toString()).setPositiveButton("ठीक है", null).show();
                        });
                    }
                    dialog.show();
                });
            } catch (Exception e) {
                mainHandler.post(() -> new AlertDialog.Builder(this)
                        .setTitle("CEO सत्यापन उपलब्ध नहीं")
                        .setMessage(e.getMessage() + "\\n\\nइंटरनेट और Owner Android Token जाँचें।")
                        .setPositiveButton("ठीक है", null).show());
            }
        });
    }

    private void showVoiceSettings() {
        String[] choices = new String[]{"हिंदी (भारत)", "वेक-वर्ड: आरोही", "पृष्ठभूमि सुनना: Android अनुमति और सेवा पर निर्भर", "नोटिफिकेशन से सुनना बंद किया जा सकता है"};
        new AlertDialog.Builder(this).setTitle("🎙 वॉइस सेटिंग्स")
                .setItems(choices, (d, which) -> {
                    if (which == 2) new AlertDialog.Builder(this).setTitle("पृष्ठभूमि सुनना")
                            .setMessage("Android माइक्रोफोन अनुमति, foreground notification और बैटरी प्रतिबंधों के अनुसार सेवा चलती है। Android SpeechRecognizer लगातार wake-word इंजन की गारंटी नहीं देता।")
                            .setPositiveButton("समझ गया", null).show();
                }).setNegativeButton("बंद करें", null).show();
    }

    private void showTeamManagement() {
        networkExecutor.execute(() -> {
            try {
                JSONObject response = ownerApiRequest("/api/employees", "GET", null);
                JSONArray employees = response.optJSONArray("employees");
                StringBuilder summary = new StringBuilder("Owner / CEO: आप\\nAI Manager: Arohi\\n\\nक्लाउड कर्मचारी सूची:\\n");
                if (employees == null || employees.length() == 0) {
                    summary.append("अभी कोई कर्मचारी प्रोफाइल नहीं है।");
                } else {
                    for (int i = 0; i < employees.length(); i++) {
                        JSONObject employee = employees.optJSONObject(i);
                        if (employee == null) continue;
                        summary.append("• ").append(employee.optString("display_name", "कर्मचारी"))
                                .append(" — ").append(employee.optString("department", "general"))
                                .append(" (").append(employee.optString("status", "active")).append(")\\n");
                    }
                }
                String text = summary.toString();
                mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("♟ क्लाउड टीम प्रबंधन")
                        .setMessage(text)
                        .setPositiveButton("कर्मचारी जोड़ें", (d, w) -> promptForEntry("नए कर्मचारी का नाम", "जैसे: रीना", name -> {
                            networkExecutor.execute(() -> {
                                try {
                                    JSONObject body = new JSONObject().put("name", name).put("department", "general");
                                    ownerApiRequest("/api/employees", "POST", body);
                                    mainHandler.post(() -> {
                                        Toast.makeText(this, "कर्मचारी क्लाउड अकाउंट में सेव हुआ।", Toast.LENGTH_LONG).show();
                                        showTeamManagement();
                                    });
                                } catch (Exception error) {
                                    mainHandler.post(() -> Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show());
                                }
                            });
                        }))
                        .setNeutralButton("पूरा Cloud Workspace", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/account.html"))
                        .setNegativeButton("बंद करें", null).show());
            } catch (Exception error) {
                mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("क्लाउड टीम उपलब्ध नहीं")
                        .setMessage(error.getMessage() + "\\n\\nइंटरनेट और इसी अकाउंट का Android Token जाँचें।")
                        .setPositiveButton("फिर कोशिश करें", (d, w) -> showTeamManagement())
                        .setNegativeButton("Cloud Workspace", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/account.html"))
                        .show());
            }
        });
    }

    private void showArohiManager() {
        EditText goalInput = new EditText(this);
        goalInput.setHint("आरोही को बताइए कि टीम से कौन-सा काम करवाना है");
        goalInput.setMinLines(3);
        goalInput.setGravity(android.view.Gravity.TOP);
        new AlertDialog.Builder(this).setTitle("♟ Arohi AI Manager")
                .setMessage("आरोही काम को 2–4 सुरक्षित टेक्स्ट टास्क में बाँटेगी। कर्मचारी काम करेंगे और आरोही परिणाम की समीक्षा करेगी।")
                .setView(goalInput)
                .setPositiveButton("टीम में काम बाँटें", (dialog, which) -> {
                    String goal = goalInput.getText().toString().trim();
                    if (goal.isEmpty()) {
                        Toast.makeText(this, "पहले काम का लक्ष्य लिखें।", Toast.LENGTH_LONG).show();
                        return;
                    }
                    networkExecutor.execute(() -> {
                        try {
                            JSONObject planned = ownerApiRequest("/api/manager/plan", "POST", new JSONObject().put("goal", goal));
                            String batchId = planned.optString("batch_id", "");
                            JSONArray tasks = planned.optJSONArray("tasks");
                            StringBuilder summary = new StringBuilder("आरोही ने यह काम बाँटा है:\n\n");
                            if (tasks != null) {
                                for (int i = 0; i < tasks.length(); i++) {
                                    JSONObject task = tasks.optJSONObject(i);
                                    if (task == null) continue;
                                    summary.append("• ").append(task.optString("title", "टास्क"))
                                            .append(" — ").append(task.optString("employee_name", "General Employee")).append("\n");
                                }
                            }
                            String planSummary = summary.toString();
                            mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("काम का प्लान तैयार")
                                    .setMessage(planSummary)
                                    .setPositiveButton("टीम से काम करवाएँ", (d, w) -> executeManagerBatch(batchId, false))
                                    .setNeutralButton("Cloud Workspace", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/account.html"))
                                    .setNegativeButton("अभी नहीं", null).show());
                        } catch (Exception error) {
                            mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("Manager प्लान नहीं बन पाया")
                                    .setMessage(error.getMessage()).setPositiveButton("ठीक है", null).show());
                        }
                    });
                })
                .setNegativeButton("रद्द करें", null).show();
    }

    private void executeManagerBatch(String batchId, boolean retry) {
        if (batchId == null || batchId.isEmpty()) {
            Toast.makeText(this, "Manager batch ID उपलब्ध नहीं है।", Toast.LENGTH_LONG).show();
            return;
        }
        networkExecutor.execute(() -> {
            try {
                if (retry) ownerApiRequest("/api/manager/retry", "POST", new JSONObject().put("batchId", batchId));
                JSONObject result = ownerApiRequest("/api/manager/run", "POST", new JSONObject().put("batchId", batchId));
                String review = result.optString("review", "आरोही की समीक्षा उपलब्ध नहीं है।");
                JSONArray tasks = result.optJSONArray("tasks");
                StringBuilder report = new StringBuilder("आरोही की अंतिम समीक्षा:\n\n").append(review);
                if (tasks != null) report.append("\n\nपूरे हुए कर्मचारी टास्क: ").append(tasks.length());
                String finalReport = report.toString();
                mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("✓ टीम का काम पूरा")
                        .setMessage(finalReport).setPositiveButton("ठीक है", null).show());
            } catch (Exception error) {
                String message = error.getMessage();
                mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("टीम का काम पूरा नहीं हुआ")
                        .setMessage(message + "\n\nयदि बैच असफल हुआ है, तो उसी बैच को दोबारा चलाया जा सकता है।")
                        .setPositiveButton("इसी बैच को Retry करें", (d, w) -> executeManagerBatch(batchId, true))
                        .setNegativeButton("बंद करें", null).show());
            }
        });
    }

    private void showWorkCenter() {
        networkExecutor.execute(() -> {
            try {
                JSONObject response = ownerApiRequest("/api/tasks", "GET", null);
                JSONArray tasks = response.optJSONArray("tasks");
                int count = tasks == null ? 0 : tasks.length();
                String[] labels = new String[count];
                String[] ids = new String[count];
                String[] statuses = new String[count];
                String[] results = new String[count];
                for (int i = 0; i < count; i++) {
                    JSONObject task = tasks.optJSONObject(i);
                    if (task == null) task = new JSONObject();
                    ids[i] = task.optString("task_id", "");
                    statuses[i] = task.optString("status", "unknown");
                    results[i] = task.optString("result_text", "");
                    labels[i] = task.optString("title", "बिना शीर्षक") + " — " + statuses[i];
                }
                String message = count == 0 ? "अभी क्लाउड में कोई टास्क नहीं है।" :
                        "क्लाउड टास्क सूची\\nकिसी queued टास्क को चुनने पर Gemini उसे चलाएगा।";
                mainHandler.post(() -> {
                    AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("▣ क्लाउड कार्य केंद्र")
                            .setMessage(message)
                            .setPositiveButton("नया कार्य", (d, w) -> promptForEntry("नए कार्य का शीर्षक", "काम लिखें…", title -> {
                                networkExecutor.execute(() -> {
                                    try {
                                        JSONObject body = new JSONObject().put("title", title).put("details", "");
                                        ownerApiRequest("/api/tasks", "POST", body);
                                        mainHandler.post(() -> {
                                            Toast.makeText(this, "टास्क क्लाउड कतार में सेव हुआ।", Toast.LENGTH_LONG).show();
                                            showWorkCenter();
                                        });
                                    } catch (Exception error) {
                                        mainHandler.post(() -> Toast.makeText(this, error.getMessage(), Toast.LENGTH_LONG).show());
                                    }
                                });
                            }))
                            .setNeutralButton("Cloud Workspace", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/account.html"))
                            .setNegativeButton("बंद करें", null);
                    if (count > 0) {
                        dialog.setItems(labels, (d, which) -> {
                            if ("queued".equals(statuses[which])) {
                                networkExecutor.execute(() -> {
                                    try {
                                        JSONObject body = new JSONObject().put("taskId", ids[which]);
                                        JSONObject result = ownerApiRequest("/api/tasks/run", "POST", body);
                                        String output = result.optJSONObject("task") == null ? "टास्क पूरा हुआ।" :
                                                result.optJSONObject("task").optString("result", "टास्क पूरा हुआ।");
                                        mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("कर्मचारी का परिणाम")
                                                .setMessage(output).setPositiveButton("ठीक है", (x, y) -> showWorkCenter()).show());
                                    } catch (Exception error) {
                                        mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("टास्क पूरा नहीं हुआ")
                                                .setMessage(error.getMessage()).setPositiveButton("फिर जाँचें", (x, y) -> showWorkCenter()).show());
                                    }
                                });
                            } else {
                                String output = results[which].isEmpty() ? "स्थिति: " + statuses[which] : results[which];
                                new AlertDialog.Builder(this).setTitle(labels[which]).setMessage(output)
                                        .setPositiveButton("ठीक है", (x, y) -> showWorkCenter()).show();
                            }
                        });
                    }
                    dialog.show();
                });
            } catch (Exception error) {
                mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("क्लाउड कार्य केंद्र उपलब्ध नहीं")
                        .setMessage(error.getMessage() + "\\n\\nइंटरनेट और इसी अकाउंट का Android Token जाँचें।")
                        .setPositiveButton("फिर कोशिश करें", (d, w) -> showWorkCenter())
                        .setNegativeButton("Cloud Workspace", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/account.html"))
                        .show());
            }
        });
    }

    private void showEmployeeTestCenter() {
        Toast.makeText(this, "डिवाइस और क्लाउड Workspace की जाँच हो रही है…", Toast.LENGTH_SHORT).show();
        networkExecutor.execute(() -> {
            boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean speech = SpeechRecognizer.isRecognitionAvailable(this);
            boolean session = false;
            boolean team = false;
            boolean tasks = false;
            String cloudError = "";
            try {
                JSONObject account = ownerApiRequest("/api/session", "GET", null);
                session = account.optBoolean("ok", false);
                JSONObject employees = ownerApiRequest("/api/employees", "GET", null);
                team = employees.optJSONArray("employees") != null;
                JSONObject work = ownerApiRequest("/api/tasks", "GET", null);
                tasks = work.optJSONArray("tasks") != null;
            } catch (Exception error) {
                cloudError = error.getMessage();
            }
            boolean[] results = new boolean[]{mic, speech, session, team, tasks};
            String[] checks = new String[]{
                    "माइक्रोफोन अनुमति",
                    "वॉइस पहचान सेवा",
                    "क्लाउड अकाउंट / Token कनेक्शन",
                    "क्लाउड कर्मचारी सूची API",
                    "क्लाउड कार्य सूची API"
            };
            StringBuilder report = new StringBuilder("डिवाइस और क्लाउड जाँच रिपोर्ट\\n\\n");
            for (int i = 0; i < checks.length; i++) {
                report.append(results[i] ? "✓ " : "○ ").append(checks[i])
                        .append(results[i] ? " — उपलब्ध" : " — अभी उपलब्ध नहीं").append("\\n");
            }
            if (!cloudError.isEmpty()) report.append("\\nक्लाउड संदेश: ").append(cloudError);
            report.append("\\n\\nयह कनेक्शन और API उपलब्धता की जाँच है; यह AI परिणामों की गुणवत्ता का प्रमाण नहीं।");
            String finalReport = report.toString();
            mainHandler.post(() -> new AlertDialog.Builder(this).setTitle("✓ टेस्ट सेंटर")
                    .setMessage(finalReport)
                    .setPositiveButton("फिर जाँचें", (d, w) -> showEmployeeTestCenter())
                    .setNegativeButton("बंद करें", null).show());
        });
    }

    private void showMemoryPanel() {
        String[] options = new String[]{"सहेजी गई साझा मेमोरी खोलने के लिए वेबसाइट", "मेमोरी अनुमति बंद करें"};
        new AlertDialog.Builder(this).setTitle("✧ मेमोरी और ज्ञान")
                .setMessage("Arohi की साझा मेमोरी paired device token के माध्यम से Worker और D1 database में रहती है। केवल स्पष्ट निर्देश पर जानकारी सहेजें।")
                .setPositiveButton("वेबसाइट खोलें", (d, w) -> openWeb("https://surajstarff-svg.github.io/Arohi/"))
                .setNegativeButton("बंद करें", null).show();
    }

    private interface EntryCallback { void onSave(String value); }

    private void promptForEntry(String title, String hint, EntryCallback callback) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setSingleLine(false);
        new AlertDialog.Builder(this).setTitle(title).setView(field)
                .setPositiveButton("सेव करें", (d, w) -> {
                    String value = field.getText().toString().trim();
                    if (!value.isEmpty()) callback.onSave(value);
                }).setNegativeButton("रद्द करें", null).show();
    }

    private int dp(int n) {
        return (int)(n * getResources().getDisplayMetrics().density);
    }

    private TextView label(String text, int size, int color) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        return v;
    }

    private GradientDrawable rounded(int color, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(20));
        d.setStroke(dp(1), strokeColor);
        return d;
    }

    private void styleButton(Button button, boolean primary) {
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setTextColor(Color.WHITE);
        GradientDrawable premium = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                primary
                    ? new int[]{Color.rgb(24, 112, 190), Color.rgb(48, 75, 180), Color.rgb(112, 55, 165)}
                    : new int[]{Color.rgb(25, 57, 104), Color.rgb(39, 48, 103), Color.rgb(76, 43, 120)});
        premium.setCornerRadius(dp(18));
        premium.setStroke(dp(1), primary ? Color.rgb(157, 239, 255) : Color.rgb(139, 170, 255));
        button.setBackground(premium);
        button.setElevation(dp(7));
        button.setPadding(dp(10), dp(5), dp(10), dp(5));
    }

    private void applyTheme() {
        if (rootLayout == null) return;
        if (lightTheme) {
            rootLayout.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.rgb(239,244,255), Color.rgb(220,229,255), Color.rgb(242,232,255)}));
            if (chat != null) chat.setTextColor(Color.rgb(28,38,68));
            if (input != null) {
                input.setTextColor(Color.rgb(28,38,68));
                input.setHintTextColor(Color.rgb(110,120,150));
            }
            if (chatCard != null) chatCard.setBackground(rounded(Color.rgb(255,255,255), Color.rgb(205,216,245)));
            if (themeButton != null) themeButton.setText("⚙");
        } else {
            rootLayout.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{Color.rgb(7,11,25), Color.rgb(17,27,58), Color.rgb(37,22,67)}));
            if (chat != null) chat.setTextColor(Color.WHITE);
            if (input != null) {
                input.setTextColor(Color.WHITE);
                input.setHintTextColor(Color.GRAY);
            }
            if (chatCard != null) chatCard.setBackground(rounded(Color.rgb(18,27,52), Color.rgb(55,73,125)));
            if (themeButton != null) themeButton.setText("⚙");
        themeButton.setTextSize(getResources().getConfiguration().screenWidthDp < 360 ? 11 : 12);
        }
    }

    private boolean compactHeightForLayout() { return getResources().getConfiguration().screenHeightDp < 650; }

    private void buildScreen() {
        lightTheme = prefs.getBoolean("light_theme", false);
        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setPadding(dp(18), dp(24), dp(18), dp(8));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setOrientation(LinearLayout.HORIZONTAL);

        TextView title = label("AROHI AI", 26, Color.rgb(117, 157, 255));
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setLetterSpacing(0.08f);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(46), 1));

        themeButton = new Button(this);
        themeButton.setText("⚙");
        styleButton(themeButton, false);
        themeButton.setTextSize(22);
        themeButton.setContentDescription("Arohi Settings");
        themeButton.setOnClickListener(v -> showSettingsDialog());
        header.addView(themeButton, new LinearLayout.LayoutParams(dp(48), dp(44)));
        rootLayout.addView(header);

        TextView subtitle = label("आपकी हिंदी AI मैनेजर  •  OWNER / CEO CONTROL", 11, Color.rgb(160,177,220));
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 0, 0, dp(4));
        rootLayout.addView(subtitle, new LinearLayout.LayoutParams(-1, dp(compactHeightForLayout() ? 20 : 24)));

        voiceStatus = label("‘आरोही’ कहकर बोलें — कोई बटन दबाने की जरूरत नहीं", 14, Color.rgb(170,190,245));
        voiceStatus.setGravity(Gravity.CENTER);
        voiceStatus.setPadding(0, dp(14), 0, dp(14));
        rootLayout.addView(voiceStatus, new LinearLayout.LayoutParams(-1, dp(compactHeightForLayout() ? 42 : 52)));

        voiceStatus.setText("‘आरोही’ कहकर बोलें — कोई बटन दबाने की जरूरत नहीं");

        FrameLayout orbFrame = new FrameLayout(this);
        orbFrame.setClipChildren(false);
        ImageView brandLogo = new ImageView(this);
        brandLogo.setImageResource(R.drawable.solid_ai_logo);
        brandLogo.setContentDescription("Solid AI gold A logo");
        brandLogo.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        brandLogo.setBackground(rounded(Color.rgb(12, 19, 45), Color.rgb(105, 205, 255)));
        brandLogo.setElevation(dp(12));
        FrameLayout.LayoutParams logoParams = new FrameLayout.LayoutParams(dp(104), dp(104), Gravity.CENTER);
        orbFrame.addView(brandLogo, logoParams);
        LinearLayout.LayoutParams orbParams = new LinearLayout.LayoutParams(-1, dp(112));
        orbParams.setMargins(0, dp(2), 0, dp(4));
        rootLayout.addView(orbFrame, orbParams);

        LinearLayout voiceControls = new LinearLayout(this);
        voiceControls.setGravity(Gravity.CENTER);
        voiceControls.setOrientation(LinearLayout.HORIZONTAL);
        listenButton = new Button(this);
        listenButton.setText("🎙 वॉइस मोड शुरू करें");
        styleButton(listenButton, true);
        listenButton.setOnClickListener(v -> startVoiceMode());
        Button pauseVoice = new Button(this);
        pauseVoice.setText("■ रोकें");
        styleButton(pauseVoice, false);
        pauseVoice.setOnClickListener(v -> stopVoiceMode());
        LinearLayout.LayoutParams voiceButtonParams = new LinearLayout.LayoutParams(0, dp(48), 1);
        voiceButtonParams.setMargins(dp(4), 0, dp(4), 0);
        voiceControls.addView(listenButton, voiceButtonParams);
        voiceControls.addView(pauseVoice, voiceButtonParams);
        rootLayout.addView(voiceControls, new LinearLayout.LayoutParams(-1, dp(52)));

        LinearLayout dashboard = new LinearLayout(this);
        dashboard.setOrientation(LinearLayout.VERTICAL);
        String[][] tiles = new String[][]{{"♟  टीम प्रबंधन", "कर्मचारी और भूमिकाएँ"}, {"▣  कार्य केंद्र", "काम और प्रगति"}, {"✓  टेस्ट सेंटर", "कर्मचारी गुणवत्ता जाँच"}, {"✧  मेमोरी", "ज्ञान और निर्देश"}};
        for (int row = 0; row < 2; row++) {
            LinearLayout tileRow = new LinearLayout(this);
            tileRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 2; col++) {
                String[] tile = tiles[row * 2 + col];
                TextView tileView = label(tile[0] + "\\n" + tile[1], 11, Color.rgb(231, 239, 255));
                tileView.setGravity(Gravity.CENTER);
                tileView.setPadding(dp(5), dp(4), dp(5), dp(4));
                tileView.setBackground(rounded(Color.rgb(20, 32, 65), Color.rgb(77, 119, 210)));
                final int tileIndex = row * 2 + col;
                tileView.setClickable(true);
                tileView.setFocusable(true);
                tileView.setOnClickListener(v -> {
                    if (tileIndex == 0) showTeamManagement();
                    else if (tileIndex == 1) showWorkCenter();
                    else if (tileIndex == 2) showEmployeeTestCenter();
                    else showMemoryPanel();
                });
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, dp(compactHeightForLayout() ? 38 : 46), 1);
                tileParams.setMargins(dp(3), dp(2), dp(3), dp(2));
                tileRow.addView(tileView, tileParams);
            }
            dashboard.addView(tileRow);
        }
        rootLayout.addView(dashboard, new LinearLayout.LayoutParams(-1, dp(compactHeightForLayout() ? 82 : 98)));

        chatCard = new LinearLayout(this);
        chatCard.setOrientation(LinearLayout.VERTICAL);
        chatCard.setPadding(dp(6), dp(6), dp(6), dp(6));
        chatCard.setBackground(rounded(Color.rgb(18,27,52), Color.rgb(55,73,125)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        chat = label("", 15, Color.WHITE);
        chat.setPadding(dp(14), dp(14), dp(14), dp(14));
        scroll.addView(chat);
        chatCard.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams chatParams = new LinearLayout.LayoutParams(-1, 0, 1);
        chatParams.setMargins(0, dp(4), 0, dp(6));
        chatCard.setVisibility(View.GONE);

        // Voice-only interface: no text field, send button, or manual microphone button.
        chatCard.setVisibility(View.VISIBLE);
        rootLayout.addView(chatCard, chatParams);

        TextView note = label("Arohi: आपकी मैनेजर  •  आप: Owner / CEO", 9, Color.GRAY);
        note.setGravity(Gravity.CENTER);
        rootLayout.addView(note, new LinearLayout.LayoutParams(-1, dp(16)));

        // Fixed viewport: keep primary controls in place without page scrolling.
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        int screenHeightDp = getResources().getConfiguration().screenHeightDp;
        boolean compactHeight = screenHeightDp < 650;
        int sidePadding = screenWidthDp < 360 ? 10 : (screenWidthDp < 400 ? 14 : 18);
        rootLayout.setClipChildren(false);
        rootLayout.setClipToPadding(false);
        rootLayout.setPadding(dp(sidePadding), dp(compactHeight ? 8 : 14),
                dp(sidePadding), dp(compactHeight ? 8 : 14));
        setContentView(rootLayout);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        applyTheme();
    }

    @Override public void onInit(int status) {
        if (status == TextToSpeech.SUCCESS) {
            int result = tts.setLanguage(new Locale("hi", "IN"));
            ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                       result != TextToSpeech.LANG_NOT_SUPPORTED;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) {}
                @Override public void onDone(String id) { if ("arohi_reply".equals(id)) scheduleWakeListening(350); }
                @Override public void onError(String id) { if ("arohi_reply".equals(id)) scheduleWakeListening(700); }
            });
        }
    }

    private void restoreChatState() {
        String savedTranscript = prefs.getString("chat_transcript", "");
        if (savedTranscript != null && !savedTranscript.isEmpty()) {
            chat.setText(savedTranscript);
        }

        String savedHistory = prefs.getString("ai_history", "[]");
        try {
            JSONArray restored = new JSONArray(savedHistory);
            JSONArray safeHistory = new JSONArray();
            int start = Math.max(0, restored.length() - 20);
            for (int i = start; i < restored.length(); i++) {
                JSONObject item = restored.optJSONObject(i);
                if (item == null) continue;
                String role = item.optString("role", "");
                String text = item.optString("text", "");
                if (("user".equals(role) || "model".equals(role)) && !text.isEmpty()) {
                    safeHistory.put(new JSONObject().put("role", role).put("text", text));
                }
            }
            aiHistory = safeHistory;
        } catch (Exception ignored) {
            aiHistory = new JSONArray();
            prefs.edit().remove("ai_history").apply();
        }
    }

    private void persistChatState() {
        String transcript = chat.getText().toString();
        if (transcript.length() > 24000) {
            transcript = transcript.substring(transcript.length() - 24000);
            int firstBreak = transcript.indexOf('\n');
            if (firstBreak >= 0) transcript = transcript.substring(firstBreak + 1);
            chat.setText(transcript);
        }
        prefs.edit().putString("chat_transcript", transcript)
                .putString("ai_history", aiHistory.toString())
                .apply();
    }

    private void confirmClearChat() {
        new AlertDialog.Builder(this)
                .setTitle("चैट इतिहास साफ करें?")
                .setMessage("इस डिवाइस में सेव चैट और AI बातचीत का संदर्भ साफ हो जाएगा। यह वापस नहीं आएगा।")
                .setPositiveButton("साफ करें", (dialog, which) -> {
                    chat.setText("");
                    aiHistory = new JSONArray();
                    prefs.edit().remove("chat_transcript").remove("ai_history").apply();
                    addLine("Arohi AI", "जी सर, इस डिवाइस का चैट इतिहास साफ कर दिया गया है।");
                })
                .setNegativeButton("रद्द करें", null)
                .show();
    }

    private void addLine(String who, String text) {
        chat.append(who + ":\n" + text + "\n\n");
        persistChatState();
    }

    private void speak(String text) {
        if (ttsReady) tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "arohi_reply");
        else if (wakeListening) scheduleWakeListening(1000);
    }

    private void setVoiceStatus(String message) {
        if (voiceStatus != null) voiceStatus.setText(message);
    }

    private void scheduleWakeListening(long delayMs) {
        if (!wakeListening || isFinishing()) return;
        mainHandler.postDelayed(() -> {
            if (wakeListening && !waitingForAI && !isFinishing()) startListening();
        }, delayMs);
    }

    private void handleWakePhrase(String recognised) {
        String command = recognised == null ? "" : recognised.trim();
        if (command.isEmpty()) {
            if (wakeListening) scheduleWakeListening(500);
            return;
        }
        addLine("आप", command);
        setVoiceStatus("आपकी बात समझ रही हूँ…");
        handleCommand(command);
    }

    private void startVoiceMode() {
        if (prefs.getBoolean("arohi_emergency_stop", false)) {
            setVoiceStatus("Owner Emergency Stop सक्रिय है।");
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        wakeListening = true;
        setVoiceStatus("🎙 वॉइस मोड चालू — बिना wake-word के बोलें।");
        startListening();
    }

    private void stopVoiceMode() {
        wakeListening = false;
        mainHandler.removeCallbacksAndMessages(null);
        if (recognizer != null) {
            try { recognizer.cancel(); recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
        if (tts != null) tts.stop();
        setVoiceStatus("वॉइस मोड बंद है। शुरू करने के लिए 🎙 बटन दबाएँ।");
    }

    private void startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "इस फोन में आवाज़ पहचानने की सुविधा उपलब्ध नहीं है।", Toast.LENGTH_LONG).show();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_AUDIO);
            return;
        }
        if (recognizer != null) recognizer.destroy();
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { setVoiceStatus("🎙 सुन रही हूँ — आप सीधे बोल सकते हैं।"); }
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float r) {}
            @Override public void onBufferReceived(byte[] b) {}
            @Override public void onEndOfSpeech() {}
            @Override public void onError(int e) { if (wakeListening) scheduleWakeListening(900); else setVoiceStatus("आवाज़ समझ नहीं आई। फिर शुरू करें।"); }
            @Override public void onResults(Bundle b) {
                ArrayList<String> results = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (results != null && !results.isEmpty()) handleWakePhrase(results.get(0));
                else if (wakeListening) scheduleWakeListening(500);
            }
            @Override public void onPartialResults(Bundle b) {
                ArrayList<String> partial = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (partial != null && !partial.isEmpty() && wakeListening) {
                    setVoiceStatus("आप: " + partial.get(0));
                }
            }
            @Override public void onEvent(int t, Bundle p) {}
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN");
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        try { recognizer.startListening(i); }
        catch (Exception e) { if (wakeListening) scheduleWakeListening(1200); }
    }

    private String cleanAnswer(String text) {
        return text.replace("SOLID AI", "Arohi AI")
                .replace("Solid AI", "Arohi AI")
                .replace("*", "")
                .replace("__", "")
                .replace("`", "")
                .replaceAll("(?m)^#{1,6}\\s*", "")
                .trim();
    }

    private void reply(String text) {
        String clean = cleanAnswer(text);
        addLine("Arohi AI", clean);
        speak(clean);
    }

    private SimpleDateFormat indiaDateFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, new Locale("hi", "IN"));
        format.setTimeZone(TimeZone.getTimeZone("Asia/Kolkata"));
        return format;
    }

    private String timeAnswer(String text) {
        String n = text.toLowerCase(Locale.ROOT).replace("़", "").trim();
        if (n.matches(".*(कितने बजे|कितना बजा|कितना टाइम|टाइम क्या|समय क्या|क्या समय|क्या टाइम|अभी टाइम|अभी कितने बजे|what time).*")) {
            return "अभी समय है " + indiaDateFormat("hh:mm a").format(new Date());
        }
        if (n.matches(".*(तारीख|आज कौन सा दिन|आज कौनसा दिन|कौन सा वार|what.*date).*")) {
            return "आज " + indiaDateFormat("EEEE, d MMMM yyyy").format(new Date()) + " है।";
        }
        java.util.regex.Matcher future = java.util.regex.Pattern.compile("(\\d+)\\s*दिन(?:ों)?\\s*(?:के\\s*)?बाद").matcher(n);
        if (future.find()) {
            int days = Integer.parseInt(future.group(1));
            Calendar date = Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata"), new Locale("hi", "IN"));
            date.add(Calendar.DAY_OF_YEAR, days);
            return days + " दिन बाद " + indiaDateFormat("EEEE, d MMMM yyyy").format(date.getTime()) + " होगा।";
        }
        return null;
    }

    private String timerAnswer(String text) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "(\\d+)\\s*(सेकंड|सेकण्ड|मिनट|घंटा|घंटे)\\s*(का|की)?\\s*(टाइमर|timer)",
                java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(text.toLowerCase(Locale.ROOT));
        if (!m.find()) return null;
        long amount = Long.parseLong(m.group(1));
        if (amount <= 0) return "कृपया टाइमर के लिए सही समय बताइए।";
        String unit = m.group(2);
        long duration = unit.startsWith("सेक") ? amount * 1000L
                : unit.equals("मिनट") ? amount * 60000L : amount * 3600000L;
        wakeListening = false;
        if (timerRunnable != null) mainHandler.removeCallbacks(timerRunnable);
        timerRunnable = () -> {
            timerRunnable = null;
            reply("आपका टाइमर पूरा हो गया है।");
        };
        mainHandler.postDelayed(timerRunnable, duration);
        return amount + " " + unit + " का टाइमर शुरू कर दिया है।";
    }

    private String smallTalkAnswer(String text) {
        String n = text.toLowerCase(Locale.ROOT).trim();
        if (n.matches(".*(तुम्हारा नाम|आपका नाम|तुम कौन|आप कौन|who are you).*")) {
            return "मेरा नाम अरोही है। मैं आपकी स्मार्ट हिंदी AI असिस्टेंट हूँ।";
        }
        if (n.matches(".*(कैसी हो|कैसे हो|कैसी हैं|how are you).*")) {
            return "मैं ठीक हूँ। बताइए, मैं आपकी क्या मदद करूँ?";
        }
        if (n.matches(".*(धन्यवाद|शुक्रिया|थैंक).*")) return "आपका स्वागत है।";
        if (n.matches("^(नमस्ते|नमस्कार|हेलो|हैलो|hello|hi)[!,. ]*$")) {
            return "नमस्ते सर! बताइए, मैं आपकी क्या मदद करूँ?";
        }
        if (n.matches(".*(क्या कर सकती हो|क्या क्या.*कर|what can you do).*")) {
            return "मैं सवालों के जवाब दे सकती हूँ, समय और तारीख बता सकती हूँ, गणित कर सकती हूँ, टाइमर लगा सकती हूँ और YouTube तथा Maps खोल सकती हूँ।";
        }
        return null;
    }

    private String mathAnswer(String text) {
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(
                "(-?\\d+(?:\\.\\d+)?)\\s*(जमा|प्लस|plus|\\+|घटा|माइनस|minus|गुणा|multiply|x|\\*|भाग|divide|/)\\s*(-?\\d+(?:\\.\\d+)?)",
                java.util.regex.Pattern.CASE_INSENSITIVE
        ).matcher(text);

        if (!matcher.find()) return null;

        double a = Double.parseDouble(matcher.group(1));
        double b = Double.parseDouble(matcher.group(3));
        String operator = matcher.group(2).toLowerCase(Locale.ROOT);
        double answer;

        if (operator.matches("जमा|प्लस|plus|\\+")) answer = a + b;
        else if (operator.matches("घटा|माइनस|minus")) answer = a - b;
        else if (operator.matches("गुणा|multiply|x|\\*")) answer = a * b;
        else {
            if (b == 0) return "शून्य से भाग नहीं दिया जा सकता।";
            answer = a / b;
        }

        return "जवाब है " + new java.text.DecimalFormat("0.##########").format(answer);
    }

    private void handleCommand(String raw) {
        String q = raw.toLowerCase(Locale.ROOT).trim();
        addLine("आप", raw);

        if (visionAwaitingConsent) {
            if (q.matches(".*(हाँ|हां|जी हाँ|जी हां|yes|अनुमति देता हूँ|अनुमति है).*")) {
                visionAwaitingConsent = false;
                if (visionScreenAwaitingConsent) {
                    visionScreenAwaitingConsent = false;
                    launchScreenCapturePermission();
                } else {
                    launchVisionCamera();
                }
                return;
            }
            if (q.matches(".*(नहीं|ना|no|रद्द|मत करो).*")) {
                visionAwaitingConsent = false;
                visionScreenAwaitingConsent = false;
                reply("ठीक है सर, अनुरोध रद्द कर दिया है। कोई तस्वीर नहीं ली गई।");
                return;
            }
            reply("कृपया साफ बताइए—हाँ, अनुमति है या नहीं, अनुमति नहीं है।");
            return;
        }
        if (q.contains("कैमरा") && (q.contains("देख") || q.contains("चालू") || q.contains("फोटो") || q.contains("तस्वीर"))) {
            visionPrompt = raw;
            visionAwaitingConsent = true;
            reply("जी सर। क्या आप कैमरा खोलकर एक तस्वीर लेने और उसे AI से विश्लेषित कराने की अनुमति देते हैं? कृपया हाँ या नहीं कहें।");
            return;
        }
        if (q.contains("स्क्रीन") && (q.contains("देख") || q.contains("शेयर") || q.contains("पढ़"))) {
            visionPrompt = raw;
            visionScreenAwaitingConsent = true;
            visionAwaitingConsent = true;
            reply("जी सर। क्या आप इस स्क्रीन की एक तस्वीर लेने और AI से विश्लेषित कराने की अनुमति देते हैं? आपकी हाँ के बाद Android की अपनी स्क्रीन-शेयर अनुमति भी माँगी जाएगी। कृपया हाँ या नहीं कहें।");
            return;
        }

        if (q.contains("मेरा नाम") && !q.contains("क्या") && (q.contains("याद रखना") || q.contains("याद रखो"))) {
            java.util.regex.Matcher nameMatcher =
                    java.util.regex.Pattern.compile("मेरा नाम\\s+(.+?)\\s+है").matcher(raw);
            if (nameMatcher.find()) {
                String name = nameMatcher.group(1).trim();
                if (!name.isEmpty()) {
                    if (!prefs.getBoolean("memory_enabled", false)) {
                        reply("सर, मेमोरी की अनुमति अभी बंद है। पहले मेमोरी अनुमति चालू करें, फिर नाम याद रखने को कहें।");
                        return;
                    }
                    prefs.edit().putString("name", name).apply();
                    String remaining = raw.substring(nameMatcher.end())
                            .replaceFirst("^[\\s।,!?]+", "").trim();
                    if (remaining.isEmpty()) {
                        reply("ठीक है, मैं आपका नाम " + name + " याद रखूँगा।");
                        return;
                    }
                    raw = remaining;
                    q = raw.toLowerCase(Locale.ROOT).trim();
                } else {
                    reply("कृपया अपना नाम साफ-साफ बताइए।");
                    return;
                }
            } else if (q.contains("याद")) {
                reply("कृपया कहें, मेरा नाम सूरज है।");
                return;
            }
        }
        if (q.contains("मेरा नाम") && !q.contains("क्या") && q.contains("है") && !q.contains("याद")) {
            reply("जी सर, मैं इसे अभी स्थायी मेमोरी में सेव नहीं करूँगी। अगर आप चाहते हैं कि मैं याद रखूँ, तो मेमोरी अनुमति चालू करके 'इसे याद रखना' कहें।");
            return;
        }
        if (q.contains("मेरा नाम क्या") || q.contains("मुझे क्या नाम")) {
            String name = prefs.getString("name", "");
            reply(name.isEmpty() ? "आपने अभी अपना नाम नहीं बताया है।" : "आपका नाम " + name + " है।");
            return;
        }
        String time = timeAnswer(q);
        if (time != null) {
            reply(time);
            return;
        }
        String timer = timerAnswer(q);
        if (timer != null) {
            reply(timer);
            return;
        }
        String smallTalk = smallTalkAnswer(q);
        if (smallTalk != null) {
            reply(smallTalk);
            return;
        }
        String calculation = mathAnswer(q);
        if (calculation != null) {
            reply(calculation);
            return;
        }
        if (q.contains("यूट्यूब")) {
            String term = raw.replaceFirst("यूट्यूब", "")
                    .replaceFirst("(?i)^\\s*पर\\s*", "")
                    .replaceFirst("(?i)\\s*(पर)?\\s*(सर्च|खोजो|ढूँढो|ढूंढो)\\s*", " ")
                    .trim();
            if (term.isEmpty()) {
                openWeb("https://www.youtube.com");
                reply("यूट्यूब खोल रहा हूँ।");
            } else {
                openWeb("https://www.youtube.com/results?search_query=" + Uri.encode(term));
                reply(term + " के लिए YouTube खोज खोल रहा हूँ।");
            }
            return;
        }
        if (q.contains("मैप") || q.contains("नक्शा")) {
            openWeb("https://maps.google.com");
            reply("गूगल मैप खोल रहा हूँ।");
            return;
        }
        if (q.startsWith("सर्च ") || q.startsWith("खोजो ") || q.contains("गूगल पर")) {
            String term = raw.replaceFirst("(?i)गूगल पर", "").replaceFirst("(?i)^सर्च", "").replaceFirst("(?i)^खोजो", "").trim();
            if (term.isEmpty()) term = raw;
            openWeb("https://www.google.com/search?q=" + Uri.encode(term));
            reply(term + " के लिए वेब सर्च खोल रहा हूँ।");
            return;
        }
        if (q.contains("भूल जाओ") || q.contains("मेमोरी साफ")) {
            prefs.edit().remove("name").apply();
            aiHistory = new JSONArray();
            reply("जी सर, सेव किया गया नाम और इस सत्र की बातचीत का संदर्भ साफ कर दिया है।");
            return;
        }
        if (q.matches("(नमस्ते|नमस्कार|हेलो|हाय)[!,. ]*")) {
            String name = prefs.getString("name", "");
            reply("नमस्ते " + (name.isEmpty() ? "" : name) + "! बताइए, मैं आपकी क्या मदद करूँ?");
            return;
        }
        askAI(raw);
    }


private boolean shouldDelegateToManager(String question) {
    String q = question == null ? "" : question.toLowerCase(Locale.ROOT);
    String[] actionWords = {
        "बनाओ", "बनाना", "तैयार करो", "तैयार करना", "लिखो", "लिखना",
        "ड्राफ्ट", "मसौदा", "प्लान बनाओ", "योजना बनाओ", "काम बाँटो",
        "काम करो", "रिसर्च करो", "खोजकर बताओ", "स्क्रिप्ट", "कैप्शन",
        "कंटेंट", "आइडिया दो", "विचार दो", "विश्लेषण करो", "तुलना करो",
        "create", "draft", "write", "prepare", "plan", "research", "analyze",
        "analyse", "summarize", "script", "caption", "content"
    };
    boolean action = false;
    for (String word : actionWords) {
        if (q.contains(word)) { action = true; break; }
    }
    if (!action) return false;
    String[] questionOnly = {
        "क्या है", "कौन है", "कब है", "कहाँ है", "कितना है",
        "कितने बजे", "समय क्या", "तारीख क्या", "what is", "who is",
        "when is", "where is", "how much"
    };
    for (String phrase : questionOnly) {
        if (q.startsWith(phrase)) return false;
    }
    return true;
}

private String runManagerForChat(String goal) throws Exception {
    JSONObject planned = ownerApiRequest(
            "/api/manager/plan", "POST", new JSONObject().put("goal", goal)
    );
    String batchId = planned.optString("batch_id", "");
    if (batchId.isEmpty()) throw new Exception("आरोही का टीम प्लान सर्वर से नहीं मिला।");

    JSONArray plannedTasks = planned.optJSONArray("tasks");
    StringBuilder report = new StringBuilder("जी सर, मैंने आपका काम टीम को बाँटा है।\n");
    if (plannedTasks != null) {
        for (int i = 0; i < plannedTasks.length(); i++) {
            JSONObject task = plannedTasks.optJSONObject(i);
            if (task == null) continue;
            report.append("• ").append(task.optString("title", "टास्क"))
                    .append(" — ").append(task.optString("employee_name", "AI कर्मचारी"))
                    .append("\n");
        }
    }

    JSONObject completed = ownerApiRequest(
            "/api/manager/run", "POST", new JSONObject().put("batchId", batchId)
    );
    JSONArray results = completed.optJSONArray("tasks");
    report.append("\nटीम का काम: ")
            .append(results == null ? 0 : results.length())
            .append(" टास्क प्रोसेस हुए।\n\nआरोही की समीक्षा:\n")
            .append(completed.optString("review", "समीक्षा उपलब्ध नहीं है।"));
    return report.toString();
}

private void askAI(String question) {
    if (waitingForAI) {
        reply("एक जवाब अभी तैयार हो रहा है। कृपया थोड़ी देर रुकें।");
        return;
    }

    waitingForAI = true;
    addLine("Arohi AI", "आपका जवाब तैयार कर रही हूँ...");

    networkExecutor.execute(() -> {
        String answer;

        try {
            if (shouldDelegateToManager(question) && !prefs.getString("device_token", "").isEmpty()) {
                answer = runManagerForChat(question);
            } else {
                answer = sendToAI(question);
            }
        } catch (Exception e) {
            answer = "माफ़ कीजिए, अभी यह काम पूरा नहीं हो पाया। " + e.getMessage();
        }

        final String finalAnswer = answer;

        mainHandler.post(() -> {
            waitingForAI = false;

            if (!isFinishing()) {
                reply(finalAnswer);
            }
        });
    });
}

private String sendToAI(String question) throws Exception {
    HttpURLConnection connection = null;

    try {
        URL url = new URL(AI_API_URL);
        connection = (HttpURLConnection) url.openConnection();

        connection.setRequestMethod("POST");
        connection.setConnectTimeout(20000);
        connection.setReadTimeout(40000);
        connection.setDoOutput(true);

        connection.setRequestProperty(
                "Content-Type", "application/json; charset=UTF-8"
        );
        String deviceToken = prefs.getString("device_token", "");
        if (!deviceToken.isEmpty()) {
            connection.setRequestProperty("Authorization", "Bearer " + deviceToken);
        }

        JSONObject payload = new JSONObject();
        payload.put("message", question);

        JSONArray recentHistory = new JSONArray();

        int start = Math.max(0, aiHistory.length() - 10);

        for (int i = start; i < aiHistory.length(); i++) {
            recentHistory.put(aiHistory.getJSONObject(i));
        }

        payload.put("history", recentHistory);

        byte[] body = payload.toString().getBytes("UTF-8");

        try (OutputStream output = connection.getOutputStream()) {
            output.write(body);
            output.flush();
        }

        int responseCode = connection.getResponseCode();

        InputStream stream;

        if (responseCode >= 200 && responseCode < 300) {
            stream = connection.getInputStream();
        } else {
            stream = connection.getErrorStream();
        }

        if (stream == null) {
            throw new Exception("AI server response नहीं मिला।");
        }

        StringBuilder responseText = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, "UTF-8"))) {

            String line;

            while ((line = reader.readLine()) != null) {
                responseText.append(line);
            }
        }

        JSONObject result = new JSONObject(responseText.toString());

        if (responseCode < 200 || responseCode >= 300
                || !result.optBoolean("ok", false)) {
            throw new Exception(
                    result.optString("error", "AI server error")
            );
        }

        String answer = result.optString("reply", "").trim();

        if (answer.isEmpty()) {
            throw new Exception("AI का जवाब खाली मिला।");
        }

        aiHistory.put(new JSONObject()
                .put("role", "user")
                .put("text", question));

        aiHistory.put(new JSONObject()
                .put("role", "model")
                .put("text", answer));

        if (aiHistory.length() > 20) {
            JSONArray trimmedHistory = new JSONArray();

            for (int i = aiHistory.length() - 20;
                 i < aiHistory.length(); i++) {
                trimmedHistory.put(aiHistory.getJSONObject(i));
            }

            aiHistory = trimmedHistory;
        }
        prefs.edit().putString("ai_history", aiHistory.toString()).apply();

        return answer;

    } finally {
        if (connection != null) {
            connection.disconnect();
        }
    }
}

    private void toggleMemory(Button button) {
        boolean enabled = prefs.getBoolean("memory_enabled", false);
        if (enabled) {
            new AlertDialog.Builder(this)
                    .setTitle("मेमोरी अनुमति बंद करें?")
                    .setMessage("बंद करने पर Arohi नई निजी जानकारी स्थायी रूप से सेव नहीं करेगी। पहले से सेव नाम हटाना है?")
                    .setPositiveButton("बंद करें और नाम हटाएँ", (d, w) -> {
                        prefs.edit().putBoolean("memory_enabled", false).remove("name").apply();
                        button.setText("🧠 मेमोरी: अनुमति बंद");
                        reply("जी सर, मेमोरी अनुमति बंद कर दी है और सेव नाम हटा दिया है।");
                    })
                    .setNegativeButton("केवल बंद करें", (d, w) -> {
                        prefs.edit().putBoolean("memory_enabled", false).apply();
                        button.setText("🧠 मेमोरी: अनुमति बंद");
                        reply("जी सर, नई मेमोरी सेव करना बंद कर दिया है।");
                    })
                    .setNeutralButton("रद्द करें", null)
                    .show();
        } else {
            new AlertDialog.Builder(this)
                    .setTitle("मेमोरी की अनुमति")
                    .setMessage("अनुमति देने पर Arohi केवल वही निजी जानकारी सेव करेगी जिसे आप साफ तौर पर 'याद रखना' कहेंगे। अनुमति कभी भी बंद कर सकते हैं।")
                    .setPositiveButton("अनुमति दें", (d, w) -> {
                        prefs.edit().putBoolean("memory_enabled", true).apply();
                        button.setText("🧠 मेमोरी: अनुमति चालू");
                        reply("जी सर, मेमोरी अनुमति चालू है। अब केवल आपके स्पष्ट निर्देश पर जानकारी याद रखूँगी।");
                    })
                    .setNegativeButton("नहीं", null)
                    .show();
        }
    }

    private void showCompanyControl() {
        String departments = prefs.getString("arohi_departments", "");
        String message = "कंपनी का अधिकार क्रम\\n\\n"
                + "आप — Owner / CEO / Final Authority\\n"
                + "Arohi AI — Chief AI Manager\\n"
                + "AI Employees — Arohi की टीम\\n\\n"
                + "विभाग:\\n" + (departments.isEmpty() ? "अभी विभाग नहीं जोड़े गए।" : departments.replace("\\\\n", "\\n"))
                + "\\n\\nArohi आपके निर्देश लेगी, विभागों में काम बाँटने की योजना बनाएगी और रिपोर्ट देगी। "
                + "बाहरी या संवेदनशील कार्रवाई से पहले आपकी स्पष्ट मंजूरी जरूरी होगी।\\n\\n"
                + "आरोही Cloud Workspace में 2–4 सीमित टेक्स्ट टास्क कर्मचारियों को बाँट सकती है, उनका काम करवा सकती है और परिणाम की समीक्षा कर सकती है। बाहरी ऐप कार्रवाई अभी अलग सुरक्षा मंजूरी के बिना नहीं चलती।";
        new AlertDialog.Builder(this)
                .setTitle("👑 Arohi AI Company")
                .setMessage(message)
                .setPositiveButton("विभाग जोड़ें", (dialog, which) -> promptForEntry("नया विभाग", "जैसे: डिजाइन, रिसर्च, टेस्टिंग", value -> {
                    String existing = prefs.getString("arohi_departments", "");
                    String updated = existing.isEmpty() ? value : existing + "\\\\n" + value;
                    prefs.edit().putString("arohi_departments", updated).apply();
                    showCompanyControl();
                }))
                .setNegativeButton("बंद करें", null)
                .show();
    }

    private void openWeb(String url) {
        new AlertDialog.Builder(this)
                .setTitle("आपकी अनुमति चाहिए")
                .setMessage("Arohi यह लिंक बाहरी ऐप/ब्राउज़र में खोलेगी:\n" + url + "\n\nक्या आप आगे बढ़ना चाहते हैं?")
                .setPositiveButton("हाँ, खोलें", (dialog, which) -> {
                    try {
                        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "लिंक नहीं खुल सका।", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("रद्द करें", null)
                .show();
    }

    private void requestNotificationPermissionThenStart() {
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            return;
        }
        startArohiVoiceService();
    }

    private void startArohiVoiceService() {
        if (prefs.getBoolean("arohi_emergency_stop", false)) {
            wakeListening = false;
            setVoiceStatus("Owner ने Emergency Stop सक्रिय किया है।");
            return;
        }
        wakeListening = true;
        setVoiceStatus("आरोही सुन रही है — बस नाम लेकर बोलें।");
        Intent service = new Intent(this, ArohiVoiceService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(service);
        else startService(service);
    }


    private void handleVisionLaunchIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (!"com.suraj.solidai.ACTION_VISION_CAMERA".equals(action)
                && !"com.suraj.solidai.ACTION_VISION_SCREEN".equals(action)) return;
        String prompt = intent.getStringExtra("vision_prompt");
        if (prompt != null && !prompt.trim().isEmpty()) visionPrompt = prompt.trim();
        intent.setAction(null);
        if ("com.suraj.solidai.ACTION_VISION_SCREEN".equals(action)) launchScreenCapturePermission();
        else launchVisionCamera();
    }

    private void launchScreenCapturePermission() {
        if (prefs.getString("device_token", "").isEmpty()) {
            reply("पहले Owner Android Token से इस डिवाइस को जोड़ें।");
            return;
        }
        MediaProjectionManager manager = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        if (manager == null) {
            reply("इस Android में सुरक्षित Screen Capture सेवा उपलब्ध नहीं है।");
            return;
        }
        try {
            startActivityForResult(manager.createScreenCaptureIntent(), REQ_VISION_SCREEN);
        } catch (Exception error) {
            reply("Android स्क्रीन अनुमति विंडो नहीं खुल सकी।");
        }
    }

    private void registerScreenVisionReceiver() {
        screenVisionReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                String answer = intent == null ? "" : intent.getStringExtra("reply");
                if (answer != null && !answer.isEmpty() && !isFinishing()) reply(answer);
            }
        };
        IntentFilter filter = new IntentFilter("com.suraj.solidai.SCREEN_VISION_RESULT");
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenVisionReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenVisionReceiver, filter);
    }

    private void launchVisionCamera() {
        Intent camera = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        if (camera.resolveActivity(getPackageManager()) == null) {
            reply("इस फोन में कैमरा ऐप उपलब्ध नहीं है।");
            return;
        }
        try {
            startActivityForResult(camera, REQ_VISION_CAMERA);
        } catch (Exception error) {
            reply("कैमरा खोलना संभव नहीं हुआ।");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VISION_SCREEN) {
            if (resultCode != RESULT_OK || data == null) {
                reply("ठीक है सर, Android स्क्रीन अनुमति रद्द कर दी गई। कोई स्क्रीन तस्वीर नहीं ली गई।");
                return;
            }
            String token = prefs.getString("device_token", "");
            if (token.isEmpty()) {
                reply("Owner Android Token उपलब्ध नहीं है; स्क्रीन कैप्चर रद्द है।");
                return;
            }
            Intent capture = new Intent(this, ArohiScreenCaptureService.class);
            capture.setAction(ArohiScreenCaptureService.ACTION_START);
            capture.putExtra(ArohiScreenCaptureService.EXTRA_RESULT_CODE, resultCode);
            capture.putExtra(ArohiScreenCaptureService.EXTRA_RESULT_DATA, data);
            capture.putExtra(ArohiScreenCaptureService.EXTRA_PROMPT, visionPrompt);
            capture.putExtra(ArohiScreenCaptureService.EXTRA_TOKEN, token);
            try {
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(capture);
                else startService(capture);
                addLine("Arohi AI", "आपकी अनुमति से एक स्क्रीन तस्वीर का विश्लेषण शुरू हुआ है…");
            } catch (Exception error) {
                reply("Screen Capture सेवा शुरू नहीं हो सकी।");
            }
            return;
        }
        if (requestCode != REQ_VISION_CAMERA) return;
        if (resultCode != RESULT_OK || data == null || data.getExtras() == null) {
            reply("तस्वीर नहीं ली गई। कोई फोटो अपलोड नहीं की गई।");
            return;
        }
        Object image = data.getExtras().get("data");
        if (!(image instanceof Bitmap)) {
            reply("कैमरा ऐप ने तस्वीर उपलब्ध नहीं कराई।");
            return;
        }
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        ((Bitmap) image).compress(Bitmap.CompressFormat.JPEG, 82, output);
        byte[] imageBytes = output.toByteArray();
        if (imageBytes.length == 0 || imageBytes.length > 4_000_000) {
            reply("तस्वीर का आकार सुरक्षित सीमा से बाहर है।");
            return;
        }
        if (prefs.getString("device_token", "").isEmpty()) {
            reply("पहले अपने Owner Android Token से इस डिवाइस को जोड़ें।");
            return;
        }
        addLine("Arohi AI", "तस्वीर का सुरक्षित विश्लेषण कर रही हूँ…");
        networkExecutor.execute(() -> {
            String answer;
            try {
                answer = sendVisionImage(imageBytes, visionPrompt);
            } catch (Exception error) {
                answer = "तस्वीर का विश्लेषण नहीं हो पाया। " + error.getMessage();
            }
            final String result = answer;
            mainHandler.post(() -> {
                if (!isFinishing()) reply(result);
            });
        });
    }

    private String sendVisionImage(byte[] imageBytes, String prompt) throws Exception {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("https://solid-ai-api.surajstarff.workers.dev/api/vision");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(45000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Authorization", "Bearer " + prefs.getString("device_token", ""));
            JSONObject payload = new JSONObject();
            payload.put("consent", true);
            payload.put("mimeType", "image/jpeg");
            payload.put("imageBase64", Base64.encodeToString(imageBytes, Base64.NO_WRAP));
            payload.put("prompt", prompt == null ? "" : prompt.substring(0, Math.min(prompt.length(), 1000)));
            try (OutputStream stream = connection.getOutputStream()) {
                stream.write(payload.toString().getBytes("UTF-8"));
            }
            int status = connection.getResponseCode();
            InputStream response = status >= 200 && status < 300 ? connection.getInputStream() : connection.getErrorStream();
            if (response == null) throw new Exception("सर्वर से जवाब नहीं मिला।");
            StringBuilder text = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(response, "UTF-8"))) {
                String line;
                while ((line = reader.readLine()) != null) text.append(line);
            }
            JSONObject result = new JSONObject(text.toString());
            if (status < 200 || status >= 300 || !result.optBoolean("ok", false)) {
                throw new Exception(result.optString("error", "Vision server error"));
            }
            return result.optString("reply", "तस्वीर का विश्लेषण पूरा हुआ।");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_AUDIO && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
            setVoiceStatus("माइक्रोफोन अनुमति मिल गई। 🎙 वॉइस मोड शुरू करें।");
        } else if (requestCode == REQ_AUDIO) {
            Toast.makeText(this, "आवाज़ के लिए माइक्रोफोन अनुमति जरूरी है।", Toast.LENGTH_LONG).show();
        } else if (requestCode == REQ_NOTIFICATIONS) {
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) {
                setVoiceStatus("🎙 वॉइस मोड शुरू करने के लिए बटन दबाएँ।");
            } else {
                setVoiceStatus("🎙 वॉइस मोड शुरू करने के लिए बटन दबाएँ।");
            }
        }
    }

    @Override protected void onDestroy() {
        if (screenVisionReceiver != null) {
            try { unregisterReceiver(screenVisionReceiver); } catch (Exception ignored) { }
            screenVisionReceiver = null;
        }
        if (timerRunnable != null) mainHandler.removeCallbacks(timerRunnable);
        if (recognizer != null) recognizer.destroy();
        if (tts != null) tts.shutdown();
        networkExecutor.shutdownNow();
        super.onDestroy();
    }
}
