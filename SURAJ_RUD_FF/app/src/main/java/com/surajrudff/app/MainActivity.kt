package com.surajrudff.app

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Bg = Color(0xFF090909)
private val Panel = Color(0xFF191919)
private val Red = Color(0xFFFF3030)
private val Muted = Color(0xFFAAAAAA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("suraj_rud_ff", Context.MODE_PRIVATE)
        if (prefs.getBoolean("startup_sound", true)) {
            try { ToneGenerator(AudioManager.STREAM_MUSIC, 65).startTone(ToneGenerator.TONE_PROP_BEEP, 180) } catch (_: Exception) {}
        }
        setContent { TournamentApp() }
    }
}

private data class Match(val title: String, val mode: String, val time: String, val slots: String)

@Composable
private fun TournamentApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("suraj_rud_ff", Context.MODE_PRIVATE) }
    var page by remember { mutableStateOf("Home") }
    var playerName by remember { mutableStateOf(prefs.getString("player_name", "") ?: "") }
    var uid by remember { mutableStateOf(prefs.getString("player_uid", "") ?: "") }
    var points by remember { mutableIntStateOf(prefs.getInt("points", 0)) }
    var soundOn by remember { mutableStateOf(prefs.getBoolean("startup_sound", true)) }
    var claimNote by remember { mutableStateOf("") }
    var claimSaved by remember { mutableStateOf(false) }
    val matches = listOf(
        Match("Daily Battle", "Solo", "समय जल्द घोषित होगा", "48"),
        Match("Duo Clash", "Duo", "समय जल्द घोषित होगा", "24"),
        Match("Squad Championship", "Squad", "समय जल्द घोषित होगा", "12")
    )
    MaterialTheme(colorScheme = darkColorScheme(primary = Red, background = Bg, surface = Panel)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Panel) {
                listOf("Home", "Matches", "Ranks", "Profile", "Admin").forEach { item ->
                    NavigationBarItem(selected = page == item, onClick = { page = item },
                        icon = { Text(when(item) { "Home" -> "⌂"; "Matches" -> "⚔"; "Ranks" -> "★"; "Profile" -> "●"; else -> "⚙" }) },
                        label = { Text(item, fontSize = 10.sp) },
                        colors = NavigationBarItemDefaults.colors(selectedIconColor = Red, selectedTextColor = Red, indicatorColor = Color(0xFF382020), unselectedTextColor = Muted))
                }
            }
        }) { padding ->
            LazyColumn(Modifier.fillMaxSize().background(Bg).padding(padding).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                item { Spacer(Modifier.height(8.dp)); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column { Text("SURAJ  RUD  FF", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Black); Text("FREE FIRE TOURNAMENTS", color = Red, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    TextButton(onClick = { soundOn = !soundOn; prefs.edit().putBoolean("startup_sound", soundOn).apply() }) { Text(if (soundOn) "ध्वनि ON" else "ध्वनि OFF", color = Red) }
                } }
                when (page) {
                    "Home" -> {
                        item { Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(18.dp)).padding(18.dp)) {
                            Text("PLAY. COMPETE. RISE.", color = Red, fontWeight = FontWeight.Black)
                            Text("अपना अगला मैच चुनें", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                            Text("Free Entry · Solo / Duo / Squad", color = Muted)
                            Spacer(Modifier.height(12.dp)); Text("मेरे पॉइंट्स: $points", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        } }
                        item { Title("आने वाले मैच") }
                        items(matches.size) { MatchCard(matches[it]) }
                    }
                    "Matches" -> {
                        item { Title("टूर्नामेंट") }
                        items(matches.size) { MatchCard(matches[it]) }
                        item { Note("मैच अभी नमूना सूची हैं। असली मैच एडमिन सर्वर से प्रकाशित होने के बाद दिखेंगे।") }
                    }
                    "Ranks" -> {
                        item { Title("लीडरबोर्ड") }
                        item { Info("लीडरबोर्ड अभी उपलब्ध नहीं", "सत्यापित ऑनलाइन स्कोर सर्वर जुड़ने के बाद रैंक दिखाई जाएगी।") }
                        item { Note("पॉइंट्स केवल ऐप के अंदर का स्कोर हैं; इनका नकद मूल्य नहीं है।") }
                    }
                    "Profile" -> {
                        item { Title("खिलाड़ी प्रोफ़ाइल") }
                        item { OutlinedTextField(playerName, { playerName = it }, label = { Text("इन-गेम नाम") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                        item { OutlinedTextField(uid, { uid = it.filter(Char::isDigit).take(20) }, label = { Text("Free Fire UID") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
                        item { Button(onClick = { prefs.edit().putString("player_name", playerName).putString("player_uid", uid).apply() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Red)) { Text("प्रोफ़ाइल इस फोन में सेव करें") } }
                        item { Info("मेरे पॉइंट्स: $points", "यह फोन पर सेव डेमो स्कोर है, ऑनलाइन अकाउंट बैलेंस नहीं।") }
                    }
                    "Admin" -> {
                        item { Title("एडमिन / क्लेम") }
                        item { Info("सुरक्षित एडमिन सिस्टम बाकी है", "अभी कोई असली एडमिन लॉगिन या सर्वर अनुमति नहीं है। सुरक्षा के बिना किसी को पॉइंट बदलने की अनुमति नहीं दी गई है।") }
                        item { OutlinedTextField(claimNote, { claimNote = it; claimSaved = false }, label = { Text("क्लेम/सहायता का नोट") }, modifier = Modifier.fillMaxWidth()) }
                        item { Button(onClick = { claimSaved = claimNote.isNotBlank(); if (claimSaved) prefs.edit().putString("last_claim_note", claimNote).apply() }, colors = ButtonDefaults.buttonColors(containerColor = Red), modifier = Modifier.fillMaxWidth()) { Text("नोट इस फोन में सेव करें") } }
                        if (claimSaved) item { Info("नोट सेव हुआ", "यह केवल स्थानीय रिकॉर्ड है; किसी एडमिन को ऑनलाइन नहीं भेजा गया।") }
                        item { Note("इस संस्करण में नकद निकासी, UPI या बैंक भुगतान शामिल नहीं है।") }
                    }
                }
                item { Spacer(Modifier.height(8.dp)); OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/919691414884"))) }, modifier = Modifier.fillMaxWidth()) { Text("WhatsApp Customer Care") } }
                item { Note("Version 1.0 · Android prototype") }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}
@Composable private fun Title(value: String) { Text(value, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
@Composable private fun MatchCard(match: Match) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(15.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(match.title, color = Color.White, fontWeight = FontWeight.Bold); Text(match.mode, color = Red, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(6.dp)); Text(match.time, color = Muted, fontSize = 12.sp); Text("अधिकतम स्लॉट: ${match.slots} · Free Entry", color = Color.White, fontSize = 12.sp)
    }
}
@Composable private fun Info(title: String, body: String) { Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(14.dp)).padding(15.dp)) { Text(title, color = Color.White, fontWeight = FontWeight.Bold); Spacer(Modifier.height(4.dp)); Text(body, color = Muted, fontSize = 12.sp) } }
@Composable private fun Note(value: String) { Text(value, color = Muted, fontSize = 12.sp) }