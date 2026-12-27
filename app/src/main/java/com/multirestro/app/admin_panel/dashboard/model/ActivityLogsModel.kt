package com.multirestro.app.admin_panel.dashboard.model

data class ActivityLogsModel(
    val title: String,
    val description: String,
    val iconResId: Int,
    val bgCircleColorResId: Int,
    val iconColorResId: Int,
    val timestamp: String = ""
)
