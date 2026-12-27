package com.multirestro.app.admin_panel.dashboard.utils

import com.multirestro.app.R
import com.multirestro.app.admin_panel.dashboard.model.DashboardCardModel
import com.multirestro.app.admin_panel.dashboard.model.QuickActionModel

object DashboardUiData {

    val statsCards = listOf(
        DashboardCardModel(
            title = "Total Outlets",
            count = "128",
            isIncreased = true,
            cardBgColorResId = R.color.portal_multi_bg_light,
            textAndIconColorResId = R.color.portal_multi_primary,
            iconResId = R.drawable.ic_restaurant_24dp
        ),
        DashboardCardModel(
            title = "Active Subscriptions",
            count = "94",
            isIncreased = true,
            cardBgColorResId = R.color.portal_restaurant_bg_light,
            textAndIconColorResId = R.color.portal_restaurant_primary,
            iconResId = R.drawable.ic_star_crown_24dp
        ),
        DashboardCardModel(
            title = "Active Free Trials",
            count = "34",
            isIncreased = true,
            cardBgColorResId = R.color.portal_staff_bg_light,
            textAndIconColorResId = R.color.portal_staff_primary,
            iconResId = R.drawable.ic_card_payment_24dp
        ),
        DashboardCardModel(
            title = "Suspended Outlets",
            count = "02",
            isIncreased = false,
            cardBgColorResId = R.color.portal_restaurant_bg_light,
            textAndIconColorResId = R.color.portal_restaurant_primary,
            iconResId = R.drawable.ic_shield_24dp
        )
    )

    val quickActions = listOf(
        QuickActionModel(
            iconResId = R.drawable.ic_restaurant_24dp,
            title = "Create Outlet",
            description = "Onboard a new restaurant client",
            cardBgColorResId = R.color.portal_multi_bg_light,
            iconColorResId = R.color.portal_multi_primary
        ),
        QuickActionModel(
            iconResId = R.drawable.ic_analytics_24dp,
            title = "All Outlets",
            description = "View client directory & lock states",
            cardBgColorResId = R.color.portal_restaurant_bg_light,
            iconColorResId = R.color.portal_restaurant_primary
        ),
        QuickActionModel(
            iconResId = R.drawable.ic_history_24dp,
            title = "Audit Logs",
            description = "Inspect system activity logs",
            cardBgColorResId = R.color.portal_staff_bg_light,
            iconColorResId = R.color.portal_staff_primary
        ),
        QuickActionModel(
            iconResId = R.drawable.ic_settings_24dp,
            title = "Admin Profile",
            description = "Manage super admin credentials",
            cardBgColorResId = R.color.portal_multi_bg_light,
            iconColorResId = R.color.portal_multi_primary
        )
    )
}
