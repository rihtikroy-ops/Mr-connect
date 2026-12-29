package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusInfo
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning

private data class GuideTopic(
    val id: String,
    val badge: String,
    val badgeColor: Color,
    val title: String,
    val summary: String,
    val steps: List<String>,
    val extraNote: String? = null
)

@Composable
fun GuideScreen(
    onBack: () -> Unit,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val palette = LocalGlassPalette.current
    var query by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf("different_network") }

    val topics = remember(palette) {
        listOf(
            GuideTopic(
                id = "different_network",
                badge = "MOST IMPORTANT",
                badgeColor = StatusSuccess,
                title = "Different Network pe Kaise Chalayein? (No Host Endpoint!)",
                summary = "Ab MR Connect automatic CLOUD RELAY use karta hai. Ek phone 4G/5G pe ho aur doosra phone alag Wi-Fi ya kisi aur city mein ho — dono bina IP address / Host Endpoint ke live connect honge!",
                steps = listOf(
                    "Step 1: Dono Android phones mein MR Connect install karo.",
                    "Step 2: Dono phones mein SAME Google account se Sign In karo (password kabhi nahi maangta).",
                    "Step 3: Phone 1 (jiski screen dikhani hai) → 'Give Access' tab → 'Start Screen Sharing' dabao → Android popup mein 'Start now' allow karo.",
                    "Step 4: Phone 2 (jisme screen dekhni hai, chahe alag network pe ho) → 'Take Access' tab kholo.",
                    "Step 5: Upar active session card mein green 'Watch Live (Cloud Relay)' button dabao (ya auto-connect ho jayega). Live screen chal jayegi!",
                    "Step 6: Stop karne ke liye Phone 1 pe red 'STOP SHARING IMMEDIATELY' ya notification ka Stop dabao."
                ),
                extraNote = "Koi IP address, port number, router setting, ya same Wi-Fi ab compulsory NAHI hai! Sirf internet (4G/5G/Wi-Fi) hona chahiye."
            ),
            GuideTopic(
                id = "host_endpoint",
                badge = "OPTIONAL",
                badgeColor = StatusWarning,
                title = "Host Endpoint Kya Hai & Kaise Setup Karein?",
                summary = "Host Endpoint sirf aapke local Wi-Fi ka private address hota hai — jaise 192.168.1.12:41234 (IP : Port). Home Wi-Fi router doosre internet network (4G/5G) se is private IP par direct connection block kar deta hai, isliye pehle same Wi-Fi zaroori lagta tha.",
                steps = listOf(
                    "1) Host Endpoint compulsory hai? → BILKUL NAHI! Alag network ke liye Cloud Relay apne aap kaam karta hai.",
                    "2) Host Endpoint kab use karein? → Sirf jab dono phones ek HI Wi-Fi (ya hotspot) par hon aur aapko super-smooth 24–60 FPS chahiye.",
                    "3) Endpoint kahan dikhta hai? → Give Access tab > Screen Sharing start karo > 'Optional: Direct LAN Turbo' section open karo > 'LAN ENDPOINT: 192.168.x.x:xxxxx' copy karo.",
                    "4) Setup kaise karein? → Take Access tab > 'Optional: Direct LAN Turbo' expand karo > Host Endpoint aur Ephemeral Session Token dono paste karo > 'Connect LAN Turbo' dabao.",
                    "5) Auto-fill tip → Active session card pe 'Use Endpoint' dabane se Host Endpoint automatically fill ho jata hai!"
                ),
                extraNote = "Agar aapko '192.168...' ya '10.x.x.x' samajh nahi aata, toh tension mat lo — Direct LAN Turbo ko band hi rehne do aur Cloud Relay use karo!"
            ),
            GuideTopic(
                id = "comparison",
                badge = "COMPARISON",
                badgeColor = StatusInfo,
                title = "Cloud Relay vs Direct LAN Turbo — Kaun Sa Best Hai?",
                summary = "Dono modes ek hi app mein available hain. Aapki situation ke hisaab se app easy option choose karne deta hai:",
                steps = listOf(
                    "CLOUD RELAY (Default / Recommended): Different networks (4G/5G/Wi-Fi/different city) ✅ | Host Endpoint needed? NO ❌ | Token needed? NO ❌ | Speed: ~1–2 FPS (safe & data-friendly compressed JPEG) | Privacy: Owner-only private Firestore path, auto-deleted on Stop.",
                    "DIRECT LAN TURBO (Optional): Different networks ❌ (Same Wi-Fi / Hotspot only) | Host Endpoint needed? YES | Token needed? YES | Speed: 24–60 FPS ultra-low latency | Privacy: Encrypted token SHA-256 handshake directly between phones."
                )
            ),
            GuideTopic(
                id = "ephemeral_token",
                badge = "SECURITY",
                badgeColor = StatusInfo,
                title = "Ephemeral Session Token Kya Hai?",
                summary = "Yeh ek random temporary password/key hai jo har baar Screen Sharing start karne par naya banta hai.",
                steps = listOf(
                    "Iski zarurat SIRF optional Direct LAN Turbo (same Wi-Fi) mode mein padti hai.",
                    "Cloud Relay (different networks) mein token paste karne ki bilkul zarurat nahi hoti.",
                    "Yeh sirf RAM mein rehta hai — server par kabhi plaintext save nahi hota, aur Stop dabate hi expire ho jata hai."
                )
            ),
            GuideTopic(
                id = "give_access_guide",
                badge = "TAB 1",
                badgeColor = palette.accent,
                title = "Give Access Tab — Har Card Ka Step-by-Step Note",
                summary = "Give Access tab us phone par use hota hai jiski screen aap SHARE karna chahte ho.",
                steps = listOf(
                    "1) Host Device Identity: Batata hai phone online hai ya sharing live hai, device ID, Android version aur network type. Zarurat par 'Register / Refresh Device' dabao.",
                    "2) Screen Sharing Control: 'Start Screen Sharing' dabao → Consent warning padho → Android prompt allow karo. Start hote hi Cloud Relay apne aap chalu ho jata hai aur frames upload dikhte hain.",
                    "3) Optional Direct LAN Turbo: Yahan Host Endpoint + Token dikhta hai (SIRF same Wi-Fi high-FPS mode ke liye).",
                    "4) One-Time Pairing Code: 6-digit single-use code (5 min valid) generate karne ke liye. Jab doosra phone request bhejega, upar 'Approve / Deny' popup card aayega.",
                    "5) Live Permission Dashboard: Har permission ka asli ON/OFF status dikhata hai. Sirf Notification permission helpful hai; baaki optional hain."
                )
            ),
            GuideTopic(
                id = "take_access_guide",
                badge = "TAB 2",
                badgeColor = palette.accentSecondary,
                title = "Take Access Tab — Har Card Ka Step-by-Step Note",
                summary = "Take Access tab us phone par use hota hai jis par aap doosre phone ki screen DEKHNA chahte ho.",
                steps = listOf(
                    "1) Live Screen Viewer: Yahan doosre phone ki live screen, FPS, latency, resolution, mode badge ('CLOUD RELAY' ya 'LAN TURBO') aur Fullscreen / Disconnect buttons milte hain.",
                    "2) Active & Pending Sessions (Fastest!): Jaise hi Host phone screen share chalu karega, yahan session card dikhega — 'Watch Live (Cloud Relay)' dabao aur screen live chal jayegi!",
                    "3) Pair With 6-Digit Code: Agar pehle pairing request bhejni ho, toh Host ka 6-digit code yahan daalo aur 'Send Connection Request' dabao.",
                    "4) Optional Direct LAN Turbo: Collapsed by default. Sirf same Wi-Fi par 24–60 FPS ke liye kholo.",
                    "5) Paired Personal Devices: Aapke Google account se jude saare registered phones aur unka ONLINE/SHARING status."
                )
            ),
            GuideTopic(
                id = "permissions_guide",
                badge = "PERMISSIONS",
                badgeColor = StatusWarning,
                title = "Permissions Guide — Kya Allow Karein aur Kyu?",
                summary = "MR Connect unnecessary permissions kabhi nahi maangta (no Contacts, no SMS, no Gallery scan).",
                steps = listOf(
                    "Notifications (Recommended): Android 13+ mein active sharing notification aur 1-tap Stop button dikhane ke liye.",
                    "Screen Capture (Per Session): Har baar sharing start karte waqt Android khud poochta hai.",
                    "Display Over Other Apps (Optional): Floating reminder badge ke liye — off rehne par bhi app full work karta hai.",
                    "Photos & Media (Zero Permission): Sirf Photo Picker khulta hai jab aap khud 1 photo chuno.",
                    "Microphone & Bluetooth (Optional): Video-only screen sharing ke liye inhe Allow karne ki zarurat NAHI hai."
                )
            ),
            GuideTopic(
                id = "settings_diag_guide",
                badge = "TAB 3",
                badgeColor = palette.accent,
                title = "Settings, Icon Studio, Diagnostics & AI Audit",
                summary = "Customization, battery tips, aur troubleshooting tools yahan milte hain.",
                steps = listOf(
                    "Google Account: Profile photo, email, Reauthenticate aur Disconnect (safe logout).",
                    "Complete Setup Guide: Yeh screen aap kisi bhi tab ke top '?' button ya Settings se khol sakte ho.",
                    "Diagnostics & Deep AI Audit: Pichle 24 ghante ke logs (errors/network/relay). 'Run Deep AI Audit' dabane se Gemini logs analyze karke exact fix batata hai.",
                    "Streaming Quality & FPS: 480p / 720p / 1080p aur 15–60 FPS presets.",
                    "Appearance & Matrix Rain: 4 neon themes + battery bachane ke liye Eco/Off option.",
                    "Icon & Badge Studio: Home screen app icon theme (Emerald / Cyan / Amber) badlo.",
                    "Battery Optimization: Agar phone screen off hote hi sharing rok de, toh 'Open Battery Settings' > Unrestricted karo."
                )
            ),
            GuideTopic(
                id = "faq",
                badge = "FAQ / HELP",
                badgeColor = StatusSuccess,
                title = "Common Problems & Solutions (Troubleshooting)",
                summary = "Koi issue aaye toh yeh quick fixes try karo:",
                steps = listOf(
                    "Q: 'App content hidden from screen share for security' + BLACK SCREEN dikh raha hai? → Yeh Android 15/16 ka built-in security shield hai! MR Connect mein ab CONTENT_SENSITIVITY_NOT_SENSITIVE fix lag gaya hai. Agar phir bhi kisi app ya emulator mein black dikhe: (1) Home button dabakar koi normal screen (Settings/Browser/Home) kholo. (2) Real Android 15/16 phone mein: Settings → About Phone → Build Number 7 baar dabao → Developer Options → 'Disable screen share protections' ON karo. (3) Banking/UPI/Password apps ko OS khud hide karta hai.",
                    "Q: Live screen nahi aa rahi? → Check karo dono phones SAME Google account se logged in hain aur internet ON hai. Give Access pe 'SHARING LIVE' dikhna chahiye, aur Take Access pe 'Watch Live (Cloud Relay)' dabao.",
                    "Q: Screen thodi slow / 1–2 FPS kyu hai? → Different network (Cloud Relay) pe data & Firebase quota bachane ke liye ~1–2 FPS compressed mode use hota hai. Smooth 24–60 FPS ke liye dono phones same Wi-Fi par connect karke optional Direct LAN Turbo use karo.",
                    "Q: 'Invalid endpoint' error aa raha hai? → Woh sirf LAN Turbo box ka message hai! Agar alag networks pe ho toh Endpoint box khaali chhod do aur upar 'Watch Live (Cloud Relay)' dabao.",
                    "Q: Screen lock hote hi sharing ruk jati hai? → Settings > Battery Optimization > Open Battery Settings > MR Connect ko 'Unrestricted' set karo.",
                    "Q: Pairing code expired dikha raha hai? → Security ke liye code 5 min mein expire hota hai. Give Access pe 'Generate Fresh Code' dabao.",
                    "Q: Water-droplet 'i' button kya hai? → Har card ke kone mein chamakte hue 'i' icon ko dabao — usi feature ka aasaan note aur step-by-step guide khulega!"
                )
            )
        )
    }

    val filteredTopics = remember(query, topics) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) topics
        else topics.filter { t ->
            t.title.lowercase().contains(q) ||
                t.summary.lowercase().contains(q) ||
                t.badge.lowercase().contains(q) ||
                t.steps.any { it.lowercase().contains(q) } ||
                (t.extraNote?.lowercase()?.contains(q) == true)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("guide_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = palette.accent
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column {
                        Text("Setup Guide & Notes", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Step-by-step Hinglish + English manual",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.HelpOutline,
                    contentDescription = null,
                    tint = palette.accent
                )
            }
        }

        // Quick Answer Banner
        item {
            LiquidGlassCard(highlighted = true, accentOverride = StatusSuccess) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(26.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Different Networks = ZERO Setup!",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = StatusSuccess
                        )
                        Text(
                            "Ab Host Endpoint compulsory NAHI hai. Give Access pe Share dabao, Take Access pe 'Watch Live (Cloud Relay)' dabao — 4G/5G + Wi-Fi dono pe kaam karega!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusWarning.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, StatusWarning.copy(alpha = 0.5f)),
                        modifier = Modifier.clickable { onShowInfo(FeatureInfoCatalog.hostEndpointGuide) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.Router, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                            Text("Host Endpoint Info", style = MaterialTheme.typography.labelSmall, color = StatusWarning)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusSuccess.copy(alpha = 0.14f),
                        border = BorderStroke(0.7.dp, StatusSuccess.copy(alpha = 0.5f)),
                        modifier = Modifier.clickable { onShowInfo(FeatureInfoCatalog.cloudRelayGuide) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Outlined.CloudSync, contentDescription = null, tint = StatusSuccess, modifier = Modifier.size(16.dp))
                            Text("Cloud Relay Info", style = MaterialTheme.typography.labelSmall, color = StatusSuccess)
                        }
                    }
                }
            }
        }

        // Search
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search guide (e.g. host endpoint, 5G, token, code...)") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guide_search_input")
            )
        }

        // Expandable step-by-step cards
        items(filteredTopics, key = { it.id }) { topic ->
            val isExpanded = expandedId == topic.id || query.isNotBlank()
            LiquidGlassCard(
                highlighted = isExpanded,
                accentOverride = topic.badgeColor,
                modifier = Modifier.clickable {
                    expandedId = if (expandedId == topic.id) "" else topic.id
                }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        GlassStatusPill(text = topic.badge, color = topic.badgeColor)
                        Spacer(Modifier.height(6.dp))
                        Text(topic.title, style = MaterialTheme.typography.titleMedium)
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse section" else "Expand section",
                        tint = topic.badgeColor
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = topic.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                AnimatedVisibility(visible = isExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topic.steps.forEach { step ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White.copy(alpha = 0.04f),
                                border = BorderStroke(0.6.dp, topic.badgeColor.copy(alpha = 0.25f))
                            ) {
                                Text(
                                    text = step,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }
                        topic.extraNote?.let { note ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = topic.badgeColor.copy(alpha = 0.12f),
                                border = BorderStroke(0.8.dp, topic.badgeColor.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "TIP: $note",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = topic.badgeColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
