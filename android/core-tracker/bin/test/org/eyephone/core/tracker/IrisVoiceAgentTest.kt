package org.eyephone.core.tracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IrisVoiceAgentTest {
    @Test
    fun `detects hey iris wake word and extracts trailing command`() {
        val m1 = IrisVoiceAgent.detectWakeWord("Hey Iris open my profile")
        assertTrue(m1.detected)
        assertEquals("open my profile", m1.trailingCommand)

        val m2 = IrisVoiceAgent.detectWakeWord("hey irish read my profile")
        assertTrue(m2.detected)
        assertEquals("read my profile", m2.trailingCommand)

        val m3 = IrisVoiceAgent.detectWakeWord("hey harris tell me my personal details")
        assertTrue(m3.detected)
        assertEquals("tell me my personal details", m3.trailingCommand)

        val m4 = IrisVoiceAgent.detectWakeWord("hello world")
        assertFalse(m4.detected)
    }

    @Test
    fun `understands natural semantic phrasing and noisy offline transcriptions`() {
        assertEquals(VoiceCommand.ReadProfile, IrisVoiceAgent.parseCommand("Can you tell me my personal information"))
        assertEquals(VoiceCommand.OpenProfile, IrisVoiceAgent.parseCommand("Show my account details"))
        assertEquals(VoiceCommand.ReadEmergencyContact, IrisVoiceAgent.parseCommand("Who do I call in an emergency"))
        assertEquals(VoiceCommand.ReadBloodGroup, IrisVoiceAgent.parseCommand("What is my blood type"))

        // Touch Display synonyms, alternate phrases, partial commands, and ASR typos
        assertEquals(VoiceCommand.OpenScreen("TOUCH"), IrisVoiceAgent.parseCommand("Open touch display screen"))
        assertEquals(VoiceCommand.OpenScreen("TOUCH"), IrisVoiceAgent.parseCommand("Open touch screen"))
        assertEquals(VoiceCommand.OpenScreen("TOUCH"), IrisVoiceAgent.parseCommand("Go to touch display"))
        assertEquals(VoiceCommand.OpenScreen("TOUCH"), IrisVoiceAgent.parseCommand("tuch display"))
        assertEquals(VoiceCommand.LoadSampleTouchPanel, IrisVoiceAgent.parseCommand("Load sample microwave panel"))
        assertEquals(VoiceCommand.EnterTouchRegisterMode, IrisVoiceAgent.parseCommand("Register new appliance panel"))
        assertEquals(VoiceCommand.FindTouchControl("temperature"), IrisVoiceAgent.parseCommand("Where is the temperature button"))

        // Iris Vision actions
        assertEquals(VoiceCommand.StartReflex, IrisVoiceAgent.parseCommand("Start obstacle detection"))
        assertEquals(VoiceCommand.StopReflex, IrisVoiceAgent.parseCommand("Pause camera detection"))
        assertEquals(VoiceCommand.ReadScene, IrisVoiceAgent.parseCommand("What is ahead of me"))
        assertEquals(VoiceCommand.SetDebugHud(true), IrisVoiceAgent.parseCommand("Show camera preview"))

        // Routes & Navigation actions
        assertEquals(VoiceCommand.OpenScreen("ROUTES"), IrisVoiceAgent.parseCommand("Open safe roots"))
        assertEquals(VoiceCommand.SearchPlace("bus stop"), IrisVoiceAgent.parseCommand("Search for bus stop"))
        assertEquals(VoiceCommand.SearchPlace("pharmacy"), IrisVoiceAgent.parseCommand("Search pharmacy"))
        assertEquals(VoiceCommand.RefreshLocation, IrisVoiceAgent.parseCommand("Refresh location"))
        assertEquals(VoiceCommand.TestDirectionHaptic(TurnDirection.LEFT), IrisVoiceAgent.parseCommand("Test left vibration"))
        assertEquals(VoiceCommand.StopNavigation, IrisVoiceAgent.parseCommand("Stop navigation"))
        assertEquals(VoiceCommand.ReadNextTurn, IrisVoiceAgent.parseCommand("Where do I turn next"))
        assertEquals(
            VoiceCommand.SetNavGuidanceMode(NavGuidanceMode.HAPTICS_ONLY),
            IrisVoiceAgent.parseCommand("Use vibrations only"),
        )

        // Screen-aware hints return only that screen's key commands
        assertTrue(IrisVoiceAgent.screenHintsFor("ROUTES").contains("search for bus stop", ignoreCase = true))
        assertTrue(IrisVoiceAgent.screenHintsFor("TOUCH").contains("sample panel", ignoreCase = true))
        assertTrue(IrisVoiceAgent.screenHintsFor("PROFILE").contains("read my profile", ignoreCase = true))

        // Settings & Audio actions
        assertEquals(VoiceCommand.SetTorch(true), IrisVoiceAgent.parseCommand("Switch on the flashlight"))
        assertEquals(VoiceCommand.PlaySpatialPing, IrisVoiceAgent.parseCommand("Test stereo ping"))
        assertEquals(VoiceCommand.SetFusedAudio(true), IrisVoiceAgent.parseCommand("Turn on fused audio"))
        assertEquals(VoiceCommand.CycleAudioMode, IrisVoiceAgent.parseCommand("Change audio mode"))
        assertEquals(VoiceCommand.ReadCurrentScreen, IrisVoiceAgent.parseCommand("What screen am I on"))
    }

    @Test
    fun `parses profile open read update and offline question commands`() {
        assertEquals(VoiceCommand.OpenProfile, IrisVoiceAgent.parseCommand("Open my profile"))
        assertEquals(VoiceCommand.ReadProfile, IrisVoiceAgent.parseCommand("Read my profile"))
        assertEquals(
            VoiceCommand.UpdateName("Krishna"),
            IrisVoiceAgent.parseCommand("Set my name to krishna"),
        )
        assertEquals(
            VoiceCommand.UpdateBloodGroup("O POSITIVE"),
            IrisVoiceAgent.parseCommand("My blood group is o positive"),
        )
        assertEquals(
            VoiceCommand.NavigateTo("Friends Colony, Nagpur"),
            IrisVoiceAgent.parseCommand("I want to go to Friends Colony in Nagpur"),
        )
        assertTrue(IrisVoiceAgent.parseCommand("Do I need internet") is VoiceCommand.OfflineAnswer)
    }

    @Test
    fun `formats user profile clearly for speech readout`() {
        val profile = UserProfile(
            name = "Krishna",
            mobilityAid = "White Cane",
            bloodGroup = "O+",
            emergencyContactName = "Mom",
            emergencyContactPhone = "9876543210",
            homeAddress = "Friends Colony, Nagpur",
        )
        val spoken = profile.formatForSpeech()
        assertTrue(spoken.contains("Krishna"))
        assertTrue(spoken.contains("White Cane"))
        assertTrue(spoken.contains("O+"))
        assertTrue(spoken.contains("Mom"))
        assertTrue(spoken.contains("Friends Colony, Nagpur"))
    }

    @Test
    fun `parses dynamic list selection safest route read options and start navigation`() {
        assertEquals(
            VoiceCommand.SelectListItem(index = 3, kind = ListTargetKind.DESTINATION, startImmediately = false),
            IrisVoiceAgent.parseCommand("select the third destination"),
        )
        assertEquals(
            VoiceCommand.SelectListItem(index = 2, kind = ListTargetKind.ROUTE, startImmediately = true),
            IrisVoiceAgent.parseCommand("go with the second route"),
        )
        assertEquals(
            VoiceCommand.SelectListItem(index = -1, kind = ListTargetKind.AUTO, startImmediately = false),
            IrisVoiceAgent.parseCommand("pick the last option"),
        )
        assertEquals(VoiceCommand.SelectSafestRoute, IrisVoiceAgent.parseCommand("pick the safest route"))
        assertEquals(VoiceCommand.ReadOptions, IrisVoiceAgent.parseCommand("read the destinations"))
        assertEquals(VoiceCommand.StartSelectedRoute, IrisVoiceAgent.parseCommand("start turn by turn navigation"))
    }
}
