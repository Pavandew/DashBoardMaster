package com.multirestro.app.admin_panel.outlets.models

import java.io.Serializable

data class RestaurantData(
    val id: String,
    val restaurantName: String,
    val ownerName: String,
    val status: String,
    val tableCountText: String,
    val location: String,
    val logoUrl: String = ""
) : Serializable
