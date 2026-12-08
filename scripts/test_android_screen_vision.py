from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAIN = (ROOT / "app/src/main/java/com/suraj/solidai/MainActivity.java").read_text()
VOICE = (ROOT / "app/src/main/java/com/suraj/solidai/ArohiVoiceService.java").read_text()
SERVICE = (ROOT / "app/src/main/java/com/suraj/solidai/ArohiScreenCaptureService.java").read_text()
MANIFEST = (ROOT / "app/src/main/AndroidManifest.xml").read_text()

class AndroidScreenVisionContract(unittest.TestCase):
    def test_voice_requires_fresh_yes_no_consent(self):
        self.assertIn("visionAwaitingConsent = true", VOICE)
        self.assertIn("कृपया हाँ या नहीं कहें", VOICE)
        self.assertIn("ठीक है सर, कैमरा अनुरोध रद्द कर दिया है", VOICE)

    def test_screen_request_is_not_camera_request(self):
        self.assertIn('visionKind = "screen"', VOICE)
        self.assertIn("ACTION_VISION_SCREEN", VOICE)
        self.assertIn("ACTION_VISION_CAMERA", VOICE)

    def test_voice_intent_reaches_already_open_activity(self):
        self.assertIn("onNewIntent(Intent intent)", MAIN)
        self.assertIn("handleVisionLaunchIntent(intent)", MAIN)

    def test_typed_chat_screen_command_uses_screen_permission_flow(self):
        self.assertIn("visionScreenAwaitingConsent = true", MAIN)
        self.assertIn("if (visionScreenAwaitingConsent)", MAIN)
        self.assertIn("launchScreenCapturePermission()", MAIN)
        self.assertNotIn("स्क्रीन देखने की सुविधा Android की अलग सुरक्षित Screen Capture अनुमति और MediaProjection प्रक्रिया से जोड़ी जानी बाकी है", MAIN)

    def test_android_system_projection_prompt_is_required(self):
        self.assertIn("createScreenCaptureIntent()", MAIN)
        self.assertIn("REQ_VISION_SCREEN", MAIN)
        self.assertIn("resultCode != RESULT_OK", MAIN)

    def test_capture_runs_in_declared_foreground_service(self):
        self.assertIn("ArohiScreenCaptureService", MANIFEST)
        self.assertIn('android:foregroundServiceType="mediaProjection"', MANIFEST)
        self.assertIn("FOREGROUND_SERVICE_MEDIA_PROJECTION", MANIFEST)
        self.assertIn("startForeground", SERVICE)
        self.assertIn("getMediaProjection(resultCode, resultData)", SERVICE)

    def test_capture_is_one_shot_and_stops(self):
        self.assertIn("imageHandled", SERVICE)
        self.assertIn("stopCapture()", SERVICE)
        self.assertIn("activeProjection.stop()", SERVICE)
        self.assertIn("onDestroy()", SERVICE)

    def test_upload_requires_paired_device_and_fresh_consent(self):
        self.assertIn('EXTRA_TOKEN', SERVICE)
        self.assertIn('Authorization", "Bearer " + token', SERVICE)
        self.assertIn('payload.put("consent", true)', SERVICE)
        self.assertIn("/api/vision", SERVICE)

    def test_image_size_is_bounded(self):
        self.assertIn("bytes.length > 4_000_000", SERVICE)

    def test_capture_result_is_returned_to_app(self):
        self.assertIn("SCREEN_VISION_RESULT", SERVICE)
        self.assertIn("SCREEN_VISION_RESULT", MAIN)

    def test_android_time_and_date_use_india_timezone(self):
        self.assertIn('TimeZone.getTimeZone("Asia/Kolkata")', MAIN)
        self.assertIn('Calendar.getInstance(TimeZone.getTimeZone("Asia/Kolkata")', MAIN)
        self.assertIn('indiaDateFormat("hh:mm a")', MAIN)

    def test_android_ai_answers_remove_markdown_asterisks(self):
        self.assertIn('.replace("*", "")', MAIN)

if __name__ == "__main__":
    unittest.main(verbosity=2)
