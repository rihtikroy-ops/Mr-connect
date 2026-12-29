package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import coil.compose.AsyncImage
import com.example.R
import com.example.auth.attemptAutoSignIn
import com.example.auth.onGoogleSignInClicked
import com.example.core.AppMetadata
import com.example.core.FeatureInfoCatalog
import com.example.core.FeatureInfoSpec
import com.example.ui.components.DropletInfoButton
import com.example.ui.components.GlassStatusPill
import com.example.ui.components.LiquidGlassCard
import com.example.ui.components.LiquidInfoOverlay
import com.example.ui.components.MatrixRainBackground
import com.example.ui.theme.AnimationMode
import com.example.ui.theme.LocalGlassPalette
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.delay

@Composable
fun AuthScreen(
    verifiedUser: FirebaseUser? = null,
    onSignInStarted: () -> Unit = {},
    onProceedToWorkspace: () -> Unit = {},
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val palette = LocalGlassPalette.current

    var isLoading by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var activeInfo by remember { mutableStateOf<FeatureInfoSpec?>(null) }

    LaunchedEffect(Unit) {
        if (verifiedUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = onAuthSuccess,
                onUnauthenticated = {},
                scope = scope
            )
        }
    }

    LaunchedEffect(verifiedUser?.uid) {
        if (verifiedUser != null) {
            delay(1_500L)
            onProceedToWorkspace()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        MatrixRainBackground(enabled = true, animationMode = AnimationMode.BALANCED)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .border(2.dp, palette.accent.copy(alpha = 0.7f), CircleShape)
            ) {
                Image(
                    painter = painterResource(R.drawable.mr_connect_icon_fg_1798559241204),
                    contentDescription = stringResource(R.string.cd_app_logo),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = "MR CONNECT",
                style = MaterialTheme.typography.displayLarge,
                color = palette.accent,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Consent-Based Personal Device Link",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(14.dp))
            GlassStatusPill(
                text = "OAUTH 2.0 • ZERO PASSWORD STORAGE",
                color = palette.accentSecondary,
                pulsing = true
            )

            Spacer(Modifier.height(28.dp))

            LiquidGlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                highlighted = true,
                contentPadding = 22.dp
            ) {
                AnimatedContent(
                    targetState = verifiedUser != null,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "auth_verification_transition"
                ) { isVerified ->
                    if (isVerified && verifiedUser != null) {
                        val badgeScale by animateFloatAsState(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "verified_check_scale"
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("google_verified_card"),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier.size(84.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val photoUrl = verifiedUser.photoUrl?.toString()
                                if (!photoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = photoUrl,
                                        contentDescription = "Verified Google profile photo",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(76.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, StatusSuccess, CircleShape)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(76.dp)
                                            .clip(CircleShape)
                                            .border(2.5.dp, StatusSuccess, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = (verifiedUser.displayName?.firstOrNull() ?: 'M').uppercaseChar().toString(),
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = StatusSuccess
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Google account verified",
                                    tint = StatusSuccess,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(28.dp)
                                        .scale(badgeScale)
                                )
                            }

                            Spacer(Modifier.height(14.dp))
                            GlassStatusPill(
                                text = "GOOGLE ACCOUNT VERIFIED",
                                color = StatusSuccess,
                                pulsing = true
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = verifiedUser.displayName?.takeIf { it.isNotBlank() } ?: "Verified Owner",
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = verifiedUser.email.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.accent,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Session verified with Google OAuth 2.0. Entering your encrypted MR Connect workspace...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            Button(
                                onClick = onProceedToWorkspace,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StatusSuccess,
                                    contentColor = Color(0xFF001A0D)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("proceed_after_auth_button")
                            ) {
                                Text(
                                    text = "Open MR Connect Now",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Authenticate Device",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                DropletInfoButton(
                                    featureSpec = FeatureInfoCatalog.googleAuth,
                                    onShowInfo = { activeInfo = it }
                                )
                            }

                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Sign in with your Google account to securely register and pair your two personal Android devices. MR Connect never asks for or stores Gmail passwords.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(Modifier.height(18.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                SecurityFeatureLine(
                                    icon = Icons.Outlined.VerifiedUser,
                                    text = "Official Android Credential Manager OAuth 2.0"
                                )
                                SecurityFeatureLine(
                                    icon = Icons.Outlined.PhonelinkLock,
                                    text = "Strict per-user Firestore isolation & expiring codes"
                                )
                                SecurityFeatureLine(
                                    icon = Icons.Outlined.Lock,
                                    text = "Hardware Keystore encrypted ephemeral tokens"
                                )
                            }

                            Spacer(Modifier.height(22.dp))

                            Button(
                                onClick = {
                                    isLoading = true
                                    isError = false
                                    statusMessage = null
                                    onSignInStarted()
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isLoading = false
                                            isError = false
                                            statusMessage = "Authenticated successfully."
                                            onAuthSuccess()
                                        },
                                        onAuthError = { msg ->
                                            isLoading = false
                                            isError = true
                                            statusMessage = msg
                                            onProceedToWorkspace()
                                        },
                                        scope = scope,
                                        onAuthCancelled = {
                                            isLoading = false
                                            isError = false
                                            statusMessage = "Sign-in cancelled. Select an account to continue."
                                            onProceedToWorkspace()
                                        }
                                    )
                                },
                                enabled = !isLoading,
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = palette.accent,
                                    contentColor = Color(0xFF001A0D)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("google_sign_in_button")
                            ) {
                                if (isLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(22.dp),
                                        color = Color(0xFF001A0D),
                                        strokeWidth = 2.5.dp
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text("Verifying...", style = MaterialTheme.typography.titleMedium)
                                } else {
                                    Text(
                                        text = stringResource(R.string.sign_in_google),
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = statusMessage != null) {
                                Text(
                                    text = statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isError) StatusError else StatusSuccess,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            Text(
                text = "Developed by ${AppMetadata.DEVELOPER_NAME} • v${AppMetadata.versionName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        LiquidInfoOverlay(spec = activeInfo, onDismiss = { activeInfo = null })
    }
}

@Composable
private fun SecurityFeatureLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String
) {
    val palette = LocalGlassPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.accent,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
