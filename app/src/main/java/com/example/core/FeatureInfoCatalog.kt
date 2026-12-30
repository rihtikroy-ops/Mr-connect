package com.example.core

/**
 * Accurate, feature-specific documentation surfaced inside every interactive
 * water-droplet Information panel and the full Setup Guide across MR Connect.
 * Includes plain-language Hinglish + English notes and step-by-step guides.
 */
data class FeatureInfoSpec(
    val id: String,
    val title: String,
    val whatItDoes: String,
    val howToUse: String,
    val requiredPermissions: String,
    val securityImplications: String,
    val whenDisabled: String,
    val simpleNote: String = "",
    val stepByStepGuide: List<String> = emptyList()
)

object FeatureInfoCatalog {
    val cloudRelayGuide = FeatureInfoSpec(
        id = "cloud_relay_guide",
        title = "Cloud Relay (Different Networks — Recommended)",
        whatItDoes = "Automatically relays encrypted, compressed screen frames between your two personal devices via your private Firebase Firestore database — so Give Access and Take Access work seamlessly even on DIFFERENT networks (4G/5G + Wi-Fi, different cities, mobile hotspot, etc.).",
        howToUse = "Simply sign in with the same Google account on both phones. Tap 'Start Screen Sharing' on Give Access, then tap 'Watch Live (Cloud Relay)' on Take Access. NO Host Endpoint, NO IP address, and NO token typing required!",
        requiredPermissions = "INTERNET and ACCESS_NETWORK_STATE only.",
        securityImplications = "Frames are stored strictly under your private Google UID path (/users/{uid}/sessions/{sessionId}/frames/latest). Only your authenticated account can read or write them, and frames are deleted immediately when sharing stops.",
        whenDisabled = "If you stop screen sharing or disconnect, Cloud Relay stops uploading and deletes the latest frame doc instantly.",
        simpleNote = "Different network (jaise 1 phone Jio 5G pe aur 2nd phone Airtel/Wi-Fi pe) pe screen dekhne ke liye ab koi IP address ya Host Endpoint daalne ki zarurat NAHI hai! Cloud Relay apne aap dono devices ko connect kar deta hai.",
        stepByStepGuide = listOf(
            "Step 1: Dono phones mein MR Connect install karo aur SAME Google account se Sign In karo.",
            "Step 2: Jis phone ki screen share karni hai, usme 'Give Access' tab kholo aur 'Start Screen Sharing' dabao.",
            "Step 3: Android ka official permission popup aayega — 'Start now' select karo. Cloud Relay apne aap start ho jayega.",
            "Step 4: Doosre phone (chahe alag 4G/5G ya alag Wi-Fi pe ho) mein 'Take Access' tab kholo.",
            "Step 5: Upar active session dikhega — 'Watch Live (Cloud Relay)' dabao (ya auto-connect ho jayega). Screen live dikh jayegi!",
            "Note: Cloud Relay safe & free tier-friendly speed (~1–2 FPS downscaled JPEG) use karta hai taaki alag network pe bina setup ke kaam kare. High-FPS (24–60 FPS) ke liye same Wi-Fi par optional Direct LAN Turbo use kar sakte ho."
        )
    )

    val hostEndpointGuide = FeatureInfoSpec(
        id = "host_endpoint_guide",
        title = "Host Endpoint Kya Hai? (OPTIONAL Only!)",
        whatItDoes = "A Host Endpoint is simply the local Wi-Fi address (IP address + Port number, for example 192.168.1.12:41234) where the Give Access phone listens for ultra-fast direct peer-to-peer Wi-Fi streaming.",
        howToUse = "You do NOT need a Host Endpoint when using Cloud Relay (different networks). Only use Host Endpoint when BOTH phones are on the SAME Wi-Fi and you want smoother 24–60 FPS Direct LAN Turbo mode.",
        requiredPermissions = "Same Wi-Fi network (ACCESS_WIFI_STATE, INTERNET).",
        securityImplications = "Local Wi-Fi IPs (like 192.168.x.x or 10.x.x.x) are private inside your home router and cannot be reached directly from outside the internet. Direct LAN mode also requires the matching Ephemeral Session Token.",
        whenDisabled = "If you leave Host Endpoint blank, MR Connect still works across ANY two different networks automatically via Cloud Relay.",
        simpleNote = "Host Endpoint COMPULSORY NAHI hai! Yeh sirf ek local Wi-Fi ghar ka address hota hai (jaise 192.168.1.12:41234). Home Wi-Fi router doosre network (4G/5G) se direct entry block kar deta hai, isliye Host Endpoint sirf SAME Wi-Fi pe kaam karta hai. Alag network ke liye Cloud Relay automatically use hota hai!",
        stepByStepGuide = listOf(
            "Host Endpoint kaha se milega? → Give Access phone mein 'Start Screen Sharing' dabao → 'Direct LAN Turbo (Optional)' section expand karo → wahan 'LAN ENDPOINT: 192.168.x.x:xxxxx' automatically dikhega.",
            "Copy kaise karein? → Endpoint ke paas Copy icon dabao (ya Take Access mein active session ke 'Use Endpoint' button se auto-fill ho jata hai).",
            "Setup kab zaroori hai? → SIRF jab dono phones ek hi Wi-Fi router (ya ek phone ka hotspot) se jude hon aur aapko ultra-smooth 24–60 FPS chahiye.",
            "Setup kaise karein (Same Wi-Fi): 1) Give Access pe Endpoint + Token copy karo. 2) Take Access pe 'Direct LAN Turbo (Optional)' kholo. 3) Dono paste karo aur 'Connect LAN Turbo' dabao.",
            "Agar alag-alag network (5G + Wi-Fi) pe ho → Host Endpoint bilkul skip kar do! Cloud Relay se direct 'Watch Live' dabao."
        )
    )

    val ephemeralTokenGuide = FeatureInfoSpec(
        id = "ephemeral_token_guide",
        title = "Ephemeral Session Token (LAN Turbo Secret)",
        whatItDoes = "A random temporary password-like code created fresh every time screen sharing starts, used ONLY to verify your viewer during optional Direct LAN Turbo streaming.",
        howToUse = "Copy it from the Give Access LAN Turbo card and paste it into the Take Access LAN Turbo card. Not required at all for Cloud Relay!",
        requiredPermissions = "None.",
        securityImplications = "Only the SHA-256 hash is stored in Firestore — plaintext tokens are never logged or saved in cloud history. Every new sharing session creates a brand-new token.",
        whenDisabled = "When you stop sharing, the token expires forever and can never be reused.",
        simpleNote = "Yeh ek temporary security key hai jo SIRF optional same-Wi-Fi Direct LAN Turbo mode ke liye chahiye. Cloud Relay (different networks) mein iski bilkul zarurat nahi hoti.",
        stepByStepGuide = listOf(
            "Step 1: Give Access pe 'Start Screen Sharing' ke baad 'Optional: Direct LAN Turbo' card kholo.",
            "Step 2: 'Copy Token' button dabao.",
            "Step 3: Take Access pe 'Optional: Direct LAN Turbo' ke 'Ephemeral Session Token' box mein paste karo.",
            "Step 4: Har baar screen sharing band karke dobara start karne par NAYA token banta hai — purana kaam nahi karega."
        )
    )

    val googleAuth = FeatureInfoSpec(
        id = "google_auth",
        title = "Google OAuth 2.0 Sign-In",
        whatItDoes = "Authenticates your personal devices with your Google account using official Android Credential Manager tokens.",
        howToUse = "Tap 'Sign in with Google' and choose your Google account from the system sheet. Reauthenticate anytime if your session expires.",
        requiredPermissions = "Network access (INTERNET). No Gmail password or contacts permissions are ever requested.",
        securityImplications = "MR Connect never requests, stores, or transmits Google passwords. Only verified Firebase Auth session tokens protect your cloud pairing records.",
        whenDisabled = "You cannot register devices, generate pairing codes, or approve screen sharing sessions until signed in.",
        simpleNote = "Yeh official Google Login hai. App kabhi aapka Gmail password nahi maangta — dono phones ko link karne ke liye bas dono mein SAME Google account select karna hai.",
        stepByStepGuide = listOf(
            "Step 1: 'Sign in with Google' button dabao.",
            "Step 2: Android system popup se apna Google account choose karo.",
            "Step 3: Doosre phone mein bhi bilkul WAHI Google account se login karo.",
            "Step 4: Account hatane ke liye Settings > Google Account > Disconnect dabao."
        )
    )

    val deviceRegistration = FeatureInfoSpec(
        id = "device_registration",
        title = "Host Device Registration",
        whatItDoes = "Registers this Android device under your authenticated Google account with a unique encrypted identifier and live online heartbeat.",
        howToUse = "Once signed in, tap 'Register / Refresh Device' to publish this device's model, Android version, and capabilities to your private device list.",
        requiredPermissions = "Authenticated Google session and internet connectivity.",
        securityImplications = "Devices are strictly isolated to your user ID in Firestore security rules. No other account can view or target your device.",
        whenDisabled = "Your second device will not see this device online in Take Access.",
        simpleNote = "Yeh card aapke phone ko aapke Google account ke andar register karta hai taaki doosra phone isse safely pehchan sake.",
        stepByStepGuide = listOf(
            "Step 1: Login hote hi device automatically register ho jata hai.",
            "Step 2: Status pill mein 'ONLINE' (green) ya 'SHARING LIVE' (red) check karo.",
            "Step 3: Agar network badalne ke baad status refresh karna ho, toh 'Register / Refresh Device' dabao."
        )
    )

    val pairingCode = FeatureInfoSpec(
        id = "pairing_code",
        title = "OTP, NFC & Encrypted QR Pairing",
        whatItDoes = "Generates a cryptographically random 6-digit pairing code alongside an HMAC-SHA256 signed QR code (and NFC NDEF envelope) valid for 5 minutes.",
        howToUse = "Generate a code on Give Access, then either scan the Encrypted QR with 'Scan QR', hold an NFC NDEF handshake near Take Access, or type the 6 digits manually.",
        requiredPermissions = "Authenticated session + active network (optional CAMERA only when scanning QR; optional NFC).",
        securityImplications = "Codes are single-use, rate-limited, and QR/NFC envelopes carry a 16-byte HMAC-SHA256 signature tied to your Google UID so tampered or expired codes fail immediately.",
        whenDisabled = "Expired, tampered, or revoked codes/handshakes are rejected automatically.",
        simpleNote = "Ab 6-digit code type karne ke sath-sath Give Access mein encrypted QR code bhi dikhega — Take Access se 'Scan QR' dabao ya NFC tap karo aur instant verify ho jayega!",
        stepByStepGuide = listOf(
            "Step 1: Give Access device mein 'Generate 6-Digit Code' dabao.",
            "Step 2: Screen par 6-digit OTP + HMAC-SHA256 Encrypted QR code dikhega.",
            "Step 3: Take Access phone mein 'Scan QR' (CameraX) dabao, NFC tap karo, ya 6 digits manually enter karo.",
            "Step 4: Give Access phone par orange request card mein 'Approve' dabao."
        )
    )

    val mediaProjection = FeatureInfoSpec(
        id = "screen_capture",
        title = "Screen Sharing (MediaProjection)",
        whatItDoes = "Captures your Android display using the official OS MediaProjection consent pipeline and streams frames automatically via Cloud Relay (different networks) and optional LAN Turbo (same Wi-Fi).",
        howToUse = "Tap 'Start Screen Sharing', read the consent summary, approve the Android system capture dialog, and monitor the persistent notification. Tap 'Stop Sharing' anytime.",
        requiredPermissions = "Android MediaProjection consent (asked fresh each session) and Foreground Service (mediaProjection).",
        securityImplications = "Everything visible on your screen—including notifications and OTPs—is captured while active. Android displays a mandatory ongoing notification and system privacy indicator.",
        whenDisabled = "Screen capture stops instantly, the VirtualDisplay is released, Cloud Relay frames are deleted, and connected viewers stop receiving frames.",
        simpleNote = "Yeh button dabane par Android aap se permission maangega aur phir screen automatically Cloud Relay par share ho jayegi — bina kisi IP address ke!",
        stepByStepGuide = listOf(
            "Step 1: Give Access tab mein 'Start Screen Sharing' dabao.",
            "Step 2: Warning popup padho aur 'Continue to Android Prompt' dabao.",
            "Step 3: Android system dialog mein 'Entire screen' select karke 'Start now' dabao.",
            "Step 4: Red 'SHARING LIVE' status + ongoing notification aa jayega — iska matlab Cloud Relay live hai!",
            "Step 5: Jab band karna ho, red 'STOP SHARING IMMEDIATELY' button ya notification ka Stop button dabao."
        )
    )

    val permNotifications = FeatureInfoSpec(
        id = "perm_notifications",
        title = "Notification Permission",
        whatItDoes = "Allows MR Connect to show the mandatory ongoing screen-sharing indicator and quick Stop Sharing button in your notification shade.",
        howToUse = "Tap Allow to grant Android 13+ notification permission, or open system App Settings if previously denied.",
        requiredPermissions = "POST_NOTIFICATIONS (Android 13 / API 33+).",
        securityImplications = "Keeping this enabled ensures you always have visible awareness and one-tap stop control whenever screen sharing is running.",
        whenDisabled = "Android may suppress the foreground service notification on newer devices, making it harder to see or stop active sharing from the shade.",
        simpleNote = "Isse aapko hamesha upar notification bar mein dikhta rehta hai ki screen share chal rahi hai aur wahi se 1-tap mein band kar sakte ho.",
        stepByStepGuide = listOf(
            "Step 1: Permission card pe 'Allow' button dabao.",
            "Step 2: System dialog mein 'Allow' select karo.",
            "Step 3: Agar pehle Deny ho gaya ho toh 'App Settings' dabao > Notifications > ON karo."
        )
    )

    val permOverlay = FeatureInfoSpec(
        id = "perm_overlay",
        title = "Display Over Other Apps",
        whatItDoes = "Optional special access allowing MR Connect to remind you with a persistent floating stop badge when sharing over other apps.",
        howToUse = "Tap Open Settings to toggle 'Allow display over other apps' in Android system settings.",
        requiredPermissions = "SYSTEM_ALERT_WINDOW (user-granted special access).",
        securityImplications = "MR Connect never uses overlay access to obscure taps or mimic system dialogs. It is strictly optional.",
        whenDisabled = "Screen sharing still works normally using the notification shade Stop Sharing button.",
        simpleNote = "Yeh permission bilkul OPTIONAL hai. Agar off rahega tab bhi screen sharing normal chalegi.",
        stepByStepGuide = listOf(
            "Step 1: Chahe toh isse skip kar sakte ho.",
            "Step 2: Enable karna ho toh 'Open Settings' dabao aur MR Connect ke samne toggle ON karo."
        )
    )

    val permMedia = FeatureInfoSpec(
        id = "perm_media",
        title = "Photos & Media (Zero-Permission Picker)",
        whatItDoes = "Lets you choose a custom preview image for the App Icon Studio or profile badge using Android's modern Photo Picker.",
        howToUse = "No broad storage permission is required. Opening the picker grants one-time access strictly to the single photo you choose.",
        requiredPermissions = "Zero broad storage permissions (uses ActivityResultContracts.PickVisualMedia).",
        securityImplications = "MR Connect cannot browse your gallery, documents, or external storage files.",
        whenDisabled = "You simply keep the default MR Connect clock emblem and Google profile avatar.",
        simpleNote = "App aapki gallery scan nahi karta! Sirf wahi 1 photo dekhta hai jo aap khud Icon Studio mein select karte ho.",
        stepByStepGuide = listOf(
            "Step 1: Settings > Icon & Badge Studio mein jao.",
            "Step 2: 'Preview Custom Image' dabao aur koi bhi 1 photo chuno."
        )
    )

    val permAudio = FeatureInfoSpec(
        id = "perm_audio",
        title = "Microphone (Optional Audio Sharing)",
        whatItDoes = "Reserved solely for optional voice/audio commentary when the user explicitly toggles audio sharing ON in Settings.",
        howToUse = "Enable Audio Sharing in Settings before granting this permission. If you only share video, leave it denied.",
        requiredPermissions = "RECORD_AUDIO (runtime permission).",
        securityImplications = "Audio capture is strictly opt-in and inactive by default. MR Connect never records audio in the background without an active session.",
        whenDisabled = "Screen sharing remains video-only with zero microphone access.",
        simpleNote = "Sirf screen dekhne ke liye mic permission ki zarurat NAHI hai. Ise band hi rehne do jab tak audio feature enable na karo.",
        stepByStepGuide = listOf(
            "Step 1: Settings > Streaming Quality > 'Audio Sharing (Optional)' ON karo tabhi yeh active hota hai.",
            "Step 2: Warna Give Access mein Denied/Optional rehna completely normal hai."
        )
    )

    val permBluetooth = FeatureInfoSpec(
        id = "perm_bluetooth",
        title = "Nearby Devices / Bluetooth (Optional)",
        whatItDoes = "Optional Android 12+ permission used only to inspect paired audio accessory routing info while sharing.",
        howToUse = "Leave denied unless you want Bluetooth audio route diagnostics.",
        requiredPermissions = "BLUETOOTH_CONNECT (Android 12 / API 31+).",
        securityImplications = "Not used for location tracking, scanning strangers, or hidden pairing.",
        whenDisabled = "All Wi-Fi, internet, and screen-sharing features operate without interruption.",
        simpleNote = "Screen sharing ke liye Bluetooth zaroori nahi hai — ise skip kar sakte ho.",
        stepByStepGuide = listOf(
            "Step 1: Ise Allow karne ki zarurat nahi hai unless Bluetooth audio diagnostics chahiye."
        )
    )

    val takeAccessViewer = FeatureInfoSpec(
        id = "take_access_viewer",
        title = "Live Remote Screen Viewer",
        whatItDoes = "Displays the paired host device's live screen via automatic Cloud Relay (works across different networks!) or optional Direct LAN Turbo (same Wi-Fi).",
        howToUse = "When the host starts sharing, tap 'Watch Live (Cloud Relay)' on the active session card. Tap Fullscreen to expand or Disconnect anytime.",
        requiredPermissions = "INTERNET and ACCESS_NETWORK_STATE.",
        securityImplications = "Viewers can never bypass host consent. Only your authenticated Google account can access relayed frames.",
        whenDisabled = "No remote screen frames are requested or rendered.",
        simpleNote = "Yahan doosre phone ki live screen dikhegi! Different networks (4G/5G/Wi-Fi) par bas 'Watch Live (Cloud Relay)' dabana hai — koi IP/port nahi!",
        stepByStepGuide = listOf(
            "Step 1: Doosre phone (Give Access) par 'Start Screen Sharing' chalu karo.",
            "Step 2: Is phone (Take Access) par active session card ke andar 'Watch Live (Cloud Relay)' dabao.",
            "Step 3: Live frames dikhne lagenge! Fullscreen ke liye upar Expand icon dabao.",
            "Step 4: Band karne ke liye 'Disconnect Stream' dabao.",
            "Optional: Agar dono phones SAME Wi-Fi par hon aur 24–60 FPS chahiye, toh niche 'Optional: Direct LAN Turbo' khol kar endpoint & token use karo."
        )
    )

    val aiAudit = FeatureInfoSpec(
        id = "ai_audit",
        title = "AI Connection & Security Audit",
        whatItDoes = "Uses Gemini high-thinking analysis (via Firebase AI Logic & App Check) to evaluate sanitized diagnostic logs, latency trends, and permission hygiene.",
        howToUse = "Open Settings > Diagnostics and tap 'Run Deep AI Audit'. Analysis streams in real time with concrete troubleshooting recommendations.",
        requiredPermissions = "INTERNET (protected by Firebase App Check; no API key stored in APK).",
        securityImplications = "All logs are scrubbed to remove passwords, tokens, emails, and screen contents before leaving the device.",
        whenDisabled = "All local 24-hour diagnostic logs, search, filtering, copy, and export features remain fully functional offline.",
        simpleNote = "Agar connection slow ya fail ho raha ho, toh AI Audit aapke logs check karke exact solution bata deta hai (bina password ya screen photo bheje).",
        stepByStepGuide = listOf(
            "Step 1: Settings > Diagnostics & Deep AI Audit kholo.",
            "Step 2: 'Run Deep AI Audit' button dabao.",
            "Step 3: Kuch seconds mein step-by-step analysis screen pe aa jayega."
        )
    )

    val diagnostics = FeatureInfoSpec(
        id = "diagnostics",
        title = "24-Hour Rolling Diagnostics",
        whatItDoes = "Locally logs lifecycle events, auth status transitions, network changes, permission updates, Cloud Relay uploads, signaling events, and errors in a Room database for the last 24 hours.",
        howToUse = "Use search and severity filters to inspect events, copy or export a sanitized diagnostic report, or clear history anytime.",
        requiredPermissions = "Local app-private storage (zero external storage permissions).",
        securityImplications = "Sanitizer filters redact tokens, secrets, passwords, and screen pixels before persisting. Entries older than 24 hours are automatically pruned.",
        whenDisabled = "Clearing history permanently deletes local records from the device.",
        simpleNote = "Pichle 24 ghante mein app mein kya hua (errors, network change, sharing start/stop), uska safe record yahan milta hai.",
        stepByStepGuide = listOf(
            "Step 1: Settings > Diagnostics kholo.",
            "Step 2: Search ya filter (INFO / WARNING / ERROR) se events dhundo.",
            "Step 3: Bug report bhejne ke liye 'Copy Report' dabao — secrets automatically hide ho jate hain."
        )
    )

    val iconStudio = FeatureInfoSpec(
        id = "icon_studio",
        title = "Icon & Launcher Studio",
        whatItDoes = "Lets you switch between built-in MR Connect adaptive launcher themes (Neon Clock, Cyber Cyan, Stealth Amber) via Android activity-aliases, create a dynamic shortcut, and preview a custom image.",
        howToUse = "Pick a photo with the zero-permission Photo Picker to preview it inside an adaptive frame or set as your in-app badge. Choose a launcher preset to request Android launcher icon switching.",
        requiredPermissions = "Zero storage permissions (uses Photo Picker).",
        securityImplications = "Android restricts apps from arbitrarily installing unverified launcher bitmaps at runtime; only compiled adaptive aliases or pinned shortcuts are supported.",
        whenDisabled = "The default MR Connect Neon Clock adaptive icon remains active.",
        simpleNote = "Home screen ka app icon theme (Emerald / Cyan / Amber) yahan se badal sakte ho. Launcher refresh hone mein 2–5 second lag sakte hain.",
        stepByStepGuide = listOf(
            "Step 1: Settings > Icon & Badge Studio mein jao.",
            "Step 2: 'Neon Clock', 'Cyber Cyan', ya 'Stealth Amber' chip dabao.",
            "Step 3: Chahe toh 'Create Home Screen Quick Shortcut' bhi bana sakte ho."
        )
    )

    val matrixAnimation = FeatureInfoSpec(
        id = "matrix_animation",
        title = "Matrix Studio, AGSL Shaders, Parallax & Haptics",
        whatItDoes = "Customizes Matrix glyph alphabets (Katakana, Binary, Devanagari, Hex), fall speed and density sliders, Android 13+ AGSL RuntimeShader fluid glass caustics, 3D gyroscope card tilt, and haptic pulse waveforms.",
        howToUse = "Open Settings > Appearance & Matrix Rain to pick glyph sets, tune sliders, toggle AGSL GPU shaders, 3D Gyroscope parallax, and haptic feedback.",
        requiredPermissions = "VIBRATE (normal install-time permission for tactile waveforms); zero camera or location access.",
        securityImplications = "All rendering and sensor math stays strictly on-device with automatic lifecycle pause when backgrounded.",
        whenDisabled = "Falls back cleanly to lightweight static gradients with minimal battery impact.",
        simpleNote = "Yahan se aap Katakana / Devanagari / Binary Matrix glyphs, rain speed, density sliders, AGSL fluid glass shaders, 3D tilt parallax aur tactile haptic pulses customize kar sakte ho.",
        stepByStepGuide = listOf(
            "Step 1: Settings > Appearance & Matrix Rain kholo.",
            "Step 2: Apna pasandida Matrix Glyph Set aur Speed/Density slider set karo.",
            "Step 3: Android 13+ phones par AGSL GPU Fluid Glass Shaders aur 3D Parallax toggle ON rakho."
        )
    )

    val batteryOptimization = FeatureInfoSpec(
        id = "battery_optimization",
        title = "Battery Optimization Guidance",
        whatItDoes = "Explains how Android Doze and aggressive OEM battery savers can throttle active background screen sharing or drop idle signaling heartbeats.",
        howToUse = "Tap Open Battery Settings if your phone prematurely pauses active sharing while the screen is locked.",
        requiredPermissions = "None (opens standard system settings screen).",
        securityImplications = "MR Connect never tries to bypass Android force-stop restrictions or secretly restart stopped screen capture.",
        whenDisabled = "Android may suspend background network sockets after prolonged inactivity.",
        simpleNote = "Agar screen lock hone ke 1–2 minute baad sharing apne aap ruk jaye, toh Battery mode ko 'Unrestricted' kar do.",
        stepByStepGuide = listOf(
            "Step 1: 'Open Battery Settings' dabao.",
            "Step 2: MR Connect > Battery > 'Unrestricted' choose karo."
        )
    )

    val signalingTransport = FeatureInfoSpec(
        id = "signaling_transport",
        title = "H.264 MediaCodec, WebRTC, ABR & mDNS",
        whatItDoes = "Combines cross-network Cloud Relay + native libwebrtc (STUN/TURN + SDP/ICE) with Optional LAN Turbo featuring Hardware H.264 MediaCodec, Adaptive Bitrate (ABR) Auto-Scaler, and mDNS zero-IP discovery.",
        howToUse = "Use Cloud Relay automatically across different networks, or tap 'Scan Wi-Fi' inside Direct LAN Turbo on the same Wi-Fi. Probe STUN or add a TURN server under Settings.",
        requiredPermissions = "INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE.",
        securityImplications = "Cloud Relay and WebRTC signaling are strictly isolated per Google UID. Direct LAN Turbo encrypts H.264/JPEG/Audio frames with MRC2 AES-256-GCM.",
        whenDisabled = "Remote frames fall back safely from Hardware H.264 to compressed JPEG frames if a device decoder lacks support.",
        simpleNote = "Alag network pe Cloud Relay + WebRTC STUN/TURN use hota hai. Same Wi-Fi par Hardware H.264 + ABR Auto-Scaler + Scan Wi-Fi (mDNS) bina IP yaad rakhe instant connect kar deta hai!",
        stepByStepGuide = listOf(
            "Alag Networks (4G/5G/Wi-Fi): Cloud Relay automatic hai — Settings mein 'Probe STUN NAT' ya custom TURN bhi check kar sakte ho.",
            "Same Wi-Fi: Direct LAN Turbo mein 'Scan Wi-Fi' dabao → host card pe tap karo → ABR + H.264 automatic optimal quality adjust karega."
        )
    )

    val allSpecs: List<FeatureInfoSpec> = listOf(
        cloudRelayGuide,
        hostEndpointGuide,
        ephemeralTokenGuide,
        googleAuth,
        deviceRegistration,
        pairingCode,
        mediaProjection,
        takeAccessViewer,
        signalingTransport,
        permNotifications,
        permOverlay,
        permMedia,
        permAudio,
        permBluetooth,
        aiAudit,
        diagnostics,
        iconStudio,
        matrixAnimation,
        batteryOptimization
    )
}
