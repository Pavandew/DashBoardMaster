package com.multirestro.app.admin_panel.outlets.models

import java.io.Serializable

data class AdminOutletModel(
    val id: String,
    val name: String,
    val ownerName: String,
    val ownerMobile: String,
    val city: String,
    val status: String,
    val tableCountText: String,
    val logoUrl: String = "",
    val trialDaysLeft: Int = 30
) : Serializable
