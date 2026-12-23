package com.multirestro.app.staff_dash.profile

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

    @get:PropertyName("phone") @set:PropertyName("phone")
    var phone: String = "",

    @get:PropertyName("email") @set:PropertyName("email")
    var email: String = "",

    @get:PropertyName("department") @set:PropertyName("department")
    var department: String = "",

    @get:PropertyName("shift") @set:PropertyName("shift")
    var shift: String = "",

    @get:PropertyName("joiningDate") @set:PropertyName("joiningDate")
    var joiningDate: String = "",

    @get:PropertyName("status") @set:PropertyName("status")
    var status: String = "Active",

    @get:PropertyName("profilePhotoUrl") @set:PropertyName("profilePhotoUrl")
    var profilePhotoUrl: String = "",

    @get:PropertyName("profileImageUrl") @set:PropertyName("profileImageUrl")
    var profileImageUrl: String = ""
) {
    fun getEffectivePhotoUrl(): String {
        return profilePhotoUrl.ifEmpty { profileImageUrl }
    }

    fun getUnifiedMobile(): String {
        return mobile.ifEmpty { phone }
    }
}
