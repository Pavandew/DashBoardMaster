package com.multirestro.app.admin_panel.dashboard.model

data class DashboardCardModel(
    val title: String,
    val count: String,
    val isIncreased: Boolean,
    val cardBgColorResId: Int,
    val textAndIconColorResId: Int,
    val iconResId: Int
)
