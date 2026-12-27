package com.multirestro.app.admin_panel.logs.models

data class AdminAuditLogModel(
    val id: String,
    val title: String,
    val details: String,
    val category: String,
    val timestamp: String,
    val actorName: String = "Admin"
)
