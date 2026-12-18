package org.eyephone.app.voice

import android.content.Context
import org.eyephone.core.tracker.UserProfile

/** Private, 100% on-device storage for the user's profile. */
class ProfileStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): UserProfile = UserProfile(
        name = prefs.getString(KEY_NAME, "") ?: "",
        mobilityAid = prefs.getString(KEY_AID, "White Cane") ?: "White Cane",
        bloodGroup = prefs.getString(KEY_BLOOD, "") ?: "",
        emergencyContactName = prefs.getString(KEY_EMERG_NAME, "") ?: "",
        emergencyContactPhone = prefs.getString(KEY_EMERG_PHONE, "") ?: "",
        homeAddress = prefs.getString(KEY_ADDRESS, "") ?: "",
        medicalNotes = prefs.getString(KEY_NOTES, "") ?: "",
    )

    fun save(profile: UserProfile): UserProfile {
        prefs.edit()
            .putString(KEY_NAME, profile.name.trim())
            .putString(KEY_AID, profile.mobilityAid.trim())
            .putString(KEY_BLOOD, profile.bloodGroup.trim())
            .putString(KEY_EMERG_NAME, profile.emergencyContactName.trim())
            .putString(KEY_EMERG_PHONE, profile.emergencyContactPhone.trim())
            .putString(KEY_ADDRESS, profile.homeAddress.trim())
            .putString(KEY_NOTES, profile.medicalNotes.trim())
            .apply()
        return load()
    }

    private companion object {
        const val PREFS_NAME = "eyephone_user_profile_v1"
        const val KEY_NAME = "name"
        const val KEY_AID = "mobility_aid"
        const val KEY_BLOOD = "blood_group"
        const val KEY_EMERG_NAME = "emergency_name"
        const val KEY_EMERG_PHONE = "emergency_phone"
        const val KEY_ADDRESS = "home_address"
        const val KEY_NOTES = "medical_notes"
    }
}
