package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.FeatureInfoSpec
import com.example.ui.theme.LocalGlassPalette

/**
 * Realistic multi-layer liquid glass card with specular top-left reflection,
 * ambient neon rim border, and deep obsidian frosted translucency.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    highlighted: Boolean = false,
    accentOverride: Color? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = LocalGlassPalette.current
    val tilt = LocalParallaxTilt.current
    val useAgsl = LocalAgslShadersEnabled.current
    val causticShaderState = rememberCardCausticShaderState()
    val causticPhase = rememberFluidPhaseSeconds(active = useAgsl && highlighted)
    val accent = accentOverride ?: palette.accent
    val sheenShiftX = tilt.rollX * 160f
    val sheenShiftY = tilt.pitchY * 120f
    val borderBrush = Brush.linearGradient(
        colors = if (highlighted) {
            listOf(
                Color.White.copy(alpha = 0.48f),
                accent.copy(alpha = 0.85f),
                accent.copy(alpha = 0.25f),
                Color.White.copy(alpha = 0.14f)
            )
        } else {
            listOf(
                Color.White.copy(alpha = 0.26f),
                accent.copy(alpha = 0.34f),
                Color.White.copy(alpha = 0.05f),
                accent.copy(alpha = 0.18f)
            )
        },
        start = Offset(sheenShiftX * 0.4f, sheenShiftY * 0.4f),
        end = Offset(600f + sheenShiftX, 600f + sheenShiftY)
    )

    val fillBrush = Brush.verticalGradient(
        colors = listOf(
            palette.surfaceTop.copy(alpha = 0.78f),
            palette.glassFill,
            palette.surfaceBottom.copy(alpha = 0.88f)
        )
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                rotationY = tilt.rollX * 2.2f
                rotationX = -tilt.pitchY * 2.2f
                cameraDistance = 16f * density
            }
            .shadow(
                elevation = if (highlighted) 16.dp else 10.dp,
                shape = shape,
                ambientColor = accent.copy(alpha = 0.22f),
                spotColor = accent.copy(alpha = if (highlighted) 0.38f else 0.18f)
            )
            .clip(shape)
            .background(fillBrush)
            .drawBehind {
                // Specular AGSL GPU caustic sheen (or gradient sweep fallback on Android < 13)
                val brush = if (useAgsl) {
                    resolveCardCausticBrush(
                        shaderState = causticShaderState,
                        width = size.width,
                        height = size.height,
                        timeSec = causticPhase,
                        tiltX = tilt.rollX,
                        tiltY = tilt.pitchY,
                        accent = accent,
                        highlighted = highlighted
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.11f),
                            accent.copy(alpha = if (highlighted) 0.09f else 0.03f),
                            Color.Transparent
                        ),
                        start = Offset((sheenShiftX * 0.5f).coerceAtLeast(0f), (sheenShiftY * 0.4f).coerceAtLeast(0f)),
                        end = Offset(size.width * 0.65f + sheenShiftX, size.height * 0.5f + sheenShiftY)
                    )
                }
                drawRect(brush = brush)
            }
            .border(
                width = if (highlighted) 1.3.dp else 1.dp,
                brush = borderBrush,
                shape = shape
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Transparent liquid-glass water-droplet information button.
 * Reserves a minimum 48.dp touch target while displaying a compact 26.dp glass droplet visual.
 */
@Composable
fun DropletInfoButton(
    featureSpec: FeatureInfoSpec,
    onShowInfo: (FeatureInfoSpec) -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null
) {
    val palette = LocalGlassPalette.current
    val accent = tint ?: palette.accent
    val cdText = "${stringResource(R.string.cd_droplet_info)}: ${featureSpec.title}"

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .testTag("info_btn_${featureSpec.id}")
            .semantics { contentDescription = cdText }
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClick = { onShowInfo(featureSpec) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .shadow(4.dp, CircleShape, ambientColor = accent.copy(alpha = 0.35f))
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.32f),
                            accent.copy(alpha = 0.18f),
                            Color(0x6605120C)
                        ),
                        center = Offset(10f, 9f),
                        radius = 30f
                    )
                )
                .border(
                    width = 0.9.dp,
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.72f),
                            accent.copy(alpha = 0.55f),
                            Color.White.copy(alpha = 0.15f)
                        )
                    ),
                    shape = CircleShape
                )
                .drawBehind {
                    // Water droplet specular reflection dot
                    drawCircle(
                        color = Color.White.copy(alpha = 0.75f),
                        radius = 2.6.dp.toPx(),
                        center = Offset(size.width * 0.32f, size.height * 0.28f)
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "i",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                ),
                color = Color.White
            )
        }
    }
}

/**
 * Animated rounded-square transparent liquid-glass panel revealed when any
 * water-droplet info button is tapped.
 */
@Composable
fun LiquidInfoOverlay(
    spec: FeatureInfoSpec?,
    onDismiss: () -> Unit
) {
    val palette = LocalGlassPalette.current
    AnimatedVisibility(
        visible = spec != null,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(160))
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.68f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visible = spec != null,
                enter = scaleIn(
                    initialScale = 0.2f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioLowBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + fadeIn(tween(220)),
                exit = scaleOut(targetScale = 0.35f, animationSpec = tween(160)) + fadeOut(tween(150))
            ) {
                spec?.let { info ->
                    LiquidGlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                            .testTag("liquid_info_panel"),
                        shape = RoundedCornerShape(28.dp),
                        highlighted = true,
                        contentPadding = 20.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(palette.accent.copy(alpha = 0.16f))
                                        .border(1.dp, palette.accent.copy(alpha = 0.6f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "i",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                        color = palette.accent
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = info.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_info_panel_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_close_panel),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (info.simpleNote.isNotBlank()) {
                                InfoSectionRow(
                                    icon = Icons.Outlined.VerifiedUser,
                                    label = "SIMPLE NOTE (AASAAN BHASHA)",
                                    body = info.simpleNote,
                                    accent = palette.accent
                                )
                            }
                            if (info.stepByStepGuide.isNotEmpty()) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = palette.accentSecondary.copy(alpha = 0.08f),
                                    border = BorderStroke(0.85.dp, palette.accentSecondary.copy(alpha = 0.4f))
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "STEP-BY-STEP GUIDE",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = palette.accentSecondary
                                        )
                                        info.stepByStepGuide.forEachIndexed { idx, step ->
                                            Text(
                                                text = if (step.startsWith("Step ") || step.startsWith("Note:")) step else "${idx + 1}. $step",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                            InfoSectionRow(
                                icon = Icons.Outlined.VerifiedUser,
                                label = "WHAT IT DOES",
                                body = info.whatItDoes,
                                accent = palette.accent
                            )
                            InfoSectionRow(
                                icon = Icons.Outlined.TouchApp,
                                label = "HOW TO USE IT",
                                body = info.howToUse,
                                accent = palette.accentSecondary
                            )
                            InfoSectionRow(
                                icon = Icons.Outlined.Lock,
                                label = "REQUIRED PERMISSIONS",
                                body = info.requiredPermissions,
                                accent = Color(0xFF38BDF8)
                            )
                            InfoSectionRow(
                                icon = Icons.Outlined.Security,
                                label = "SECURITY IMPLICATIONS",
                                body = info.securityImplications,
                                accent = Color(0xFFFFB800)
                            )
                            InfoSectionRow(
                                icon = Icons.Outlined.PowerSettingsNew,
                                label = "WHEN DISABLED",
                                body = info.whenDisabled,
                                accent = Color(0xFFFF7A8D)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoSectionRow(
    icon: ImageVector,
    label: String,
    body: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.04f),
        border = BorderStroke(0.75.dp, accent.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun AnimatedStatusDot(
    color: Color,
    pulsing: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 10.dp
) {
    val transition = rememberInfiniteTransition(label = "status_pulse")
    val pulseScale by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_scale"
    )
    val pulseAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse_alpha"
    )

    Box(modifier = modifier.size(size * 2), contentAlignment = Alignment.Center) {
        if (pulsing) {
            Box(
                modifier = Modifier
                    .size(size * pulseScale)
                    .clip(CircleShape)
                    .background(color.copy(alpha = pulseAlpha))
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
                .border(1.dp, Color.White.copy(alpha = 0.4f), CircleShape)
        )
    }
}

@Composable
fun GlassStatusPill(
    text: String,
    color: Color,
    pulsing: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(0.9.dp, color.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            AnimatedStatusDot(color = color, pulsing = pulsing, size = 7.dp)
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = color
            )
        }
    }
}
