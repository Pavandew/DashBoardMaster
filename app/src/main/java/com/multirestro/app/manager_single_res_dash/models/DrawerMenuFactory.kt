package com.multirestro.app.manager_single_res_dash.models

import com.multirestro.app.R
import com.multirestro.app.manager_single_res_dash.settings.ManagerSettingsFragment
import com.multirestro.app.manager_single_res_dash.views.CustomerManagementFragment
import com.multirestro.app.manager_single_res_dash.views.ManagerDashboardFragment
import com.multirestro.app.manager_single_res_dash.views.MenuManagementFragment
import com.multirestro.app.manager_single_res_dash.views.OffersRewardsFragment
import com.multirestro.app.manager_single_res_dash.views.ReportsAnalyticsFragment
import com.multirestro.app.manager_single_res_dash.views.StaffManagementFragment
import com.multirestro.app.manager_single_res_dash.views.TableManagementFragment
import com.multirestro.app.notifications.alert.NotificationFragment
import com.multirestro.app.staff_dash.billing_screens.views.CashierBillingFragment
import com.multirestro.app.staff_dash.billing_screens.views.CashierOrderFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenInventoryFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenOrderFragment
import com.multirestro.app.staff_dash.kitchen_screens.views.KitchenPreparationFragment
import com.multirestro.app.staff_dash.waiter_screens.order.views.WaiterActiveOrdersFragment
import com.multirestro.app.staff_dash.waiter_screens.table.views.WaiterTablesFragment
import com.multirestro.app.subscription.views.SubscriptionPlansFragment

object DrawerMenuFactory {

    fun getMenuItems(unreadCount: Int = 0): List<DrawerMenuItem> {
        return listOf(
            // 1. Dashboard (Single item)
            DrawerMenuItem(
                id = 0,
                title = "Dashboard",
                iconRes = R.drawable.ic_dashboard_24dp,
                fragmentClass = ManagerDashboardFragment::class.java,
                isHeader = false
            ),

            // 2. Floor & Orders (Parent Header)
            DrawerMenuItem(
                id = 100,
                title = "Floor & Orders",
                iconRes = R.drawable.ic_table_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 1,
                        title = "Take Orders",
                        iconRes = R.drawable.ic_waiter_24dp,
                        fragmentClass = WaiterTablesFragment::class.java,
                        parentHeaderId = 100
                    ),
                    DrawerMenuItem(
                        id = 2,
                        title = "Track Active Orders",
                        iconRes = R.drawable.ic_order_approve_24dp,
                        fragmentClass = WaiterActiveOrdersFragment::class.java,
                        parentHeaderId = 100
                    )
                )
            ),

            // 3. Kitchen & Cooking (Parent Header)
            DrawerMenuItem(
                id = 200,
                title = "Kitchen & Cooking",
                iconRes = R.drawable.ic_chef_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 4,
                        title = "Kitchen Screen",
                        iconRes = R.drawable.ic_chef_24dp,
                        fragmentClass = KitchenOrderFragment::class.java,
                        parentHeaderId = 200
                    ),
                    DrawerMenuItem(
                        id = 5,
                        title = "Live Order Station",
                        iconRes = R.drawable.ic_chef_24dp,
                        fragmentClass = KitchenPreparationFragment::class.java,
                        parentHeaderId = 200
                    ),
                    DrawerMenuItem(
                        id = 6,
                        title = "Inventory",
                        iconRes = R.drawable.ic_inventory_24dp,
                        fragmentClass = KitchenInventoryFragment::class.java,
                        parentHeaderId = 200
                    )
                )
            ),

            // 4. Billing & Cashier (Parent Header)
            DrawerMenuItem(
                id = 300,
                title = "Billing & Cashier",
                iconRes = R.drawable.ic_receipt_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 7,
                        title = "Billing Screen",
                        iconRes = R.drawable.ic_receipt_24dp,
                        fragmentClass = CashierBillingFragment::class.java,
                        parentHeaderId = 300
                    ),
                    DrawerMenuItem(
                        id = 8,
                        title = "Quick Bill Counter",
                        iconRes = R.drawable.ic_receipt_24dp,
                        fragmentClass = CashierOrderFragment::class.java,
                        parentHeaderId = 300
                    )
                )
            ),

            // 5. Management (Parent Header)
            DrawerMenuItem(
                id = 400,
                title = "Management",
                iconRes = R.drawable.ic_settings_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 9,
                        title = "Menu Management",
                        iconRes = R.drawable.ic_menu_24dp,
                        fragmentClass = MenuManagementFragment::class.java,
                        parentHeaderId = 400
                    ),
                    DrawerMenuItem(
                        id = 3,
                        title = "Table Management",
                        iconRes = R.drawable.ic_table_24dp,
                        fragmentClass = TableManagementFragment::class.java,
                        parentHeaderId = 400
                    ),
                    DrawerMenuItem(
                        id = 10,
                        title = "Staff Management",
                        iconRes = R.drawable.ic_staffs_24dp,
                        fragmentClass = StaffManagementFragment::class.java,
                        parentHeaderId = 400
                    ),
                    DrawerMenuItem(
                        id = 12,
                        title = "Customer Management",
                        iconRes = R.drawable.ic_person_24dp,
                        fragmentClass = CustomerManagementFragment::class.java,
                        parentHeaderId = 400
                    )
                )
            ),

            // 6. Report & History (Parent Header)
            DrawerMenuItem(
                id = 600,
                title = "Report & History",
                iconRes = R.drawable.ic_sales_report_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 11,
                        title = "Reports & Analytics",
                        iconRes = R.drawable.ic_sales_report_24dp,
                        fragmentClass = ReportsAnalyticsFragment::class.java,
                        parentHeaderId = 600
                    ),
                    DrawerMenuItem(
                        id = 18,
                        title = "Paid Order History",
                        iconRes = R.drawable.ic_history_24dp,
                        fragmentClass = com.multirestro.app.manager_single_res_dash.views.PaidOrderHistoryFragment::class.java,
                        parentHeaderId = 600
                    )
                )
            ),

            // 7. Refer & Earn (+15 Days Free Pass) - Prominent Top-Level Item
            DrawerMenuItem(
                id = 13,
                title = "🎁 Refer & Earn (+15 Days)",
                iconRes = R.drawable.ic_discount_24dp,
                fragmentClass = OffersRewardsFragment::class.java,
                isHeader = false
            ),

            // 8. Notifications (Single top-level item)
            DrawerMenuItem(
                id = 14,
                title = "Notifications",
                iconRes = R.drawable.ic_notifications_24dp,
                badgeCount = unreadCount,
                fragmentClass = NotificationFragment::class.java,
                isHeader = false
            ),

            // 9. Account & Settings (Parent Header)
            DrawerMenuItem(
                id = 500,
                title = "Account & Settings",
                iconRes = R.drawable.ic_settings_24dp,
                isHeader = true,
                children = listOf(
                    DrawerMenuItem(
                        id = 17,
                        title = "Subscription & Plans",
                        iconRes = R.drawable.ic_card_payment_24dp,
                        fragmentClass = SubscriptionPlansFragment::class.java,
                        parentHeaderId = 500
                    ),
                    DrawerMenuItem(
                        id = 15,
                        title = "Settings",
                        iconRes = R.drawable.ic_settings_24dp,
                        fragmentClass = ManagerSettingsFragment::class.java,
                        parentHeaderId = 500
                    )
                )
            ),

            // 10. Logout (Single item)
            DrawerMenuItem(
                id = 16,
                title = "Logout",
                iconRes = R.drawable.ic_logout_24dp,
                isLogout = true,
                isHeader = false
            )
        )
    }
}
