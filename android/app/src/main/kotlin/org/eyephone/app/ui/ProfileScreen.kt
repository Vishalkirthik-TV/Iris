package org.eyephone.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eyephone.app.voice.VoiceAgentStatus
import org.eyephone.app.voice.VoiceAgentUiState
import org.eyephone.core.tracker.UserProfile

@Composable
internal fun ProfileScreen(
    profile: UserProfile,
    voiceState: VoiceAgentUiState,
    hasMicPermission: Boolean,
    onBack: () -> Unit,
    onSaveProfile: (UserProfile) -> Unit,
    onReadProfileAloud: () -> Unit,
    onToggleHeyIris: () -> Unit,
    onRunVoiceTestCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by remember(profile.name) { mutableStateOf(profile.name) }
    var mobilityAid by remember(profile.mobilityAid) { mutableStateOf(profile.mobilityAid) }
    var bloodGroup by remember(profile.bloodGroup) { mutableStateOf(profile.bloodGroup) }
    var emergencyName by remember(profile.emergencyContactName) { mutableStateOf(profile.emergencyContactName) }
    var emergencyPhone by remember(profile.emergencyContactPhone) { mutableStateOf(profile.emergencyContactPhone) }
    var homeAddress by remember(profile.homeAddress) { mutableStateOf(profile.homeAddress) }
    var medicalNotes by remember(profile.medicalNotes) { mutableStateOf(profile.medicalNotes) }
    var savedBanner by remember { mutableStateOf(false) }

    val voiceAccent = when (voiceState.status) {
        VoiceAgentStatus.LISTENING_COMMAND -> IrisPalette.Mint
        VoiceAgentStatus.LISTENING_WAKE_WORD -> IrisPalette.Indigo
        VoiceAgentStatus.LOADING_MODEL -> IrisPalette.Amber
        VoiceAgentStatus.UNAVAILABLE -> IrisPalette.Coral
        VoiceAgentStatus.IDLE -> IrisPalette.TextTertiary
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Centered HIG Header: < Back | My Profile | LOCAL
        item(key = "profile_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TactileGlassButton(
                    onClick = onBack,
                    contentDescriptionText = "Go back to Home screen",
                    cornerRadius = 12.dp,
                    contentPadding = 10.dp,
                ) {
                    Text(
                        text = "‹ Back",
                        color = IrisPalette.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                Text(
                    text = "My Profile",
                    color = IrisPalette.TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    modifier = Modifier.semantics { heading() },
                )

                GlassBadge(text = "LOCAL", color = IrisPalette.Indigo)
            }
        }

        // Compact Voice Control Card matching mockup
        item(key = "profile_hey_iris_card") {
            LiquidGlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
                contentPadding = 14.dp,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                PulsingStatusDot(
                                    color = voiceAccent,
                                    isPulsing = voiceState.isListeningEnabled,
                                    size = 8.dp,
                                )
                                Text(
                                    text = voiceState.status.label,
                                    color = IrisPalette.Indigo,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "100% private on-device storage",
                                color = IrisPalette.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        TactileGlassButton(
                            onClick = onToggleHeyIris,
                            contentDescriptionText = if (voiceState.isListeningEnabled) {
                                "Pause Hey Iris offline listening"
                            } else {
                                "Start Hey Iris offline listening"
                            },
                            stateDescriptionText = if (voiceState.isListeningEnabled) "Listening" else "Paused",
                            cornerRadius = 12.dp,
                            contentPadding = 12.dp,
                        ) {
                            Text(
                                text = when {
                                    !hasMicPermission -> "Mic"
                                    voiceState.isListeningEnabled -> "Pause"
                                    else -> "Start"
                                },
                                color = IrisPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        TactileGradientButton(
                            onClick = onReadProfileAloud,
                            contentDescriptionText = "Read my profile aloud",
                            topColor = IrisPalette.CyanTop,
                            bottomColor = IrisPalette.CyanBottom,
                            cornerRadius = 12.dp,
                            contentPadding = 12.dp,
                        ) {
                            Text(
                                text = "Read Profile",
                                color = IrisPalette.TextOnBrand,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    if (voiceState.liveTranscript.isNotBlank()) {
                        Text(
                            text = "Heard: \"${voiceState.liveTranscript}\"",
                            color = IrisPalette.Cyan,
                            fontSize = 12.sp,
                        )
                    }
                    voiceState.lastError?.let { err ->
                        Text(text = err, color = IrisPalette.Coral, fontSize = 12.sp)
                    }
                }
            }
        }

        // Inset-Grouped Form Card (100% Local) with #26354D hairline dividers & #38BDF8 focus rings
        item(key = "profile_form_card") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(IrisPalette.GlassBase)
                    .border(1.dp, IrisPalette.HairlineBorder, RoundedCornerShape(16.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(IrisPalette.TertiaryFill)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = "PERSONAL & EMERGENCY INFO (100% LOCAL)",
                        color = IrisPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                    )
                }
                HairlineDivider()

                InsetProfileField("Full Name", name, "e.g. Krishna") { name = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Mobility Aid", mobilityAid, "e.g. White Cane / Guide Dog") { mobilityAid = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Blood Group", bloodGroup, "e.g. O+") { bloodGroup = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Emergency Contact Name", emergencyName, "e.g. Mom") { emergencyName = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Emergency Contact Phone", emergencyPhone, "e.g. +91 98765 43210") { emergencyPhone = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Home Address", homeAddress, "e.g. Friends Colony, Nagpur") { homeAddress = it; savedBanner = false }
                HairlineDivider(Modifier.padding(horizontal = 16.dp))
                InsetProfileField("Medical Notes", medicalNotes, "Allergies or helpful notes") { medicalNotes = it; savedBanner = false }
            }
        }

        // Full-width tactile Emerald Gradient Save Profile button (zero overlap with tab bar!)
        item(key = "profile_save_button") {
            TactileGradientButton(
                onClick = {
                    onSaveProfile(
                        UserProfile(
                            name = name,
                            mobilityAid = mobilityAid,
                            bloodGroup = bloodGroup,
                            emergencyContactName = emergencyName,
                            emergencyContactPhone = emergencyPhone,
                            homeAddress = homeAddress,
                            medicalNotes = medicalNotes,
                        ),
                    )
                    savedBanner = true
                },
                contentDescriptionText = "Save profile details locally on device",
                topColor = IrisPalette.MintTop,
                bottomColor = IrisPalette.MintBottom,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                cornerRadius = 14.dp,
                contentPadding = 14.dp,
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (savedBanner) "Profile Saved Offline ✓" else "Save Profile",
                        color = IrisPalette.TextOnBrand,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        item(key = "profile_voice_hint") {
            Text(
                text = "Voice hints: \"Hey Iris, read my profile\" · \"Hey Iris, set my name to Krishna\"",
                color = IrisPalette.TextTertiary,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun InsetProfileField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            color = IrisPalette.TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(IrisPalette.TertiaryFill)
                .border(
                    width = if (focused) 1.5.dp else 1.dp,
                    color = if (focused) IrisPalette.Cyan else IrisPalette.HairlineBorder,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) {
                Text(placeholder, color = IrisPalette.TextTertiary, fontSize = 15.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = IrisPalette.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                cursorBrush = SolidColor(IrisPalette.Cyan),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "$label input field" },
            )
        }
    }
}
