package com.restroone.app.staff_dash.profile

import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

@IgnoreExtraProperties
data class StaffProfileModel(
    @get:PropertyName("staffId") @set:PropertyName("staffId")
    var staffId: String = "",

    @get:PropertyName("staffName") @set:PropertyName("staffName")
    var staffName: String = "",

    @get:PropertyName("role") @set:PropertyName("role")
    var role: String = "",

    @get:PropertyName("gender") @set:PropertyName("gender")
    var gender: String = "",

    @get:PropertyName("mobile") @set:PropertyName("mobile")
    var mobile: String = "",

    @get:PropertyName("email") @set:PropertyName("email")
    var email: String = "",

    @get:PropertyName("shift") @set:PropertyName("shift")
    var shift: String = "",

    @get:PropertyName("joiningDate") @set:PropertyName("joiningDate")
    var joiningDate: String = "",

    @get:PropertyName("profilePhotoUrl") @set:PropertyName("profilePhotoUrl")
    var profilePhotoUrl: String = "",

    @get:PropertyName("profileImageUrl") @set:PropertyName("profileImageUrl")
    var profileImageUrl: String = ""
) {
    fun getEffectivePhotoUrl(): String {
        return profilePhotoUrl.ifEmpty { profileImageUrl }
    }
}
