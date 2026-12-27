package com.multirestro.app.utils

/**
 * Centralized constants and helper functions for user/staff roles and portals across the application.
 * Prevents typos and ensures type safety for role checking.
 */
object AppRoleConstants {

    // Portal Types
    const val PORTAL_ADMIN_PANEL = "admin_panel"
    const val PORTAL_MULTI_RESTAURANT = "multi_restaurant"
    const val PORTAL_RESTAURANT = "restaurant_portal"
    const val PORTAL_STAFF = "staff"

    // Role String Constants
    const val ROLE_SUPER_ADMIN = "super_admin"
    const val ROLE_ADMIN = "admin"
    const val ROLE_OWNER_MULTI = "owner_multi"
    const val ROLE_OWNER_SINGLE = "owner_single"
    const val ROLE_MANAGER = "manager"

    const val ROLE_WAITER = "waiter"
    const val ROLE_WAITER_STAFF = "waiter_staff"
    const val ROLE_HEAD_WAITER = "head waiter"

    const val ROLE_CHEF = "chef"
    const val ROLE_MASTER_CHEF = "master chef"
    const val ROLE_KITCHEN = "kitchen"
    const val ROLE_CHEF_STAFF = "chef_staff"

    const val ROLE_CASHIER = "cashier"
    const val ROLE_BILLING = "billing"

    /**
     * List of assignable staff roles for creation & edit forms.
     * Uses exact mapped values matching AppRoleConstants role definitions.
     */
    val STAFF_ASSIGNABLE_ROLES = listOf(
        "Waiter",
        "Head Waiter",
        "Chef",
        "Master Chef",
        "Cashier",
        "Manager"
    )

    /**
     * List of raw backend role string constants.
     */
    val RAW_STAFF_ROLES = listOf(
        ROLE_WAITER,
        ROLE_HEAD_WAITER,
        ROLE_CHEF,
        ROLE_MASTER_CHEF,
        ROLE_CASHIER,
        ROLE_MANAGER
    )

    /**
     * Checks if the given role string represents a Super Admin or Platform Owner.
     */
    fun isSuperAdminRole(role: String): Boolean {
        val clean = role.lowercase().trim()
        return clean == ROLE_SUPER_ADMIN || clean == ROLE_ADMIN || clean == ROLE_OWNER_MULTI || clean == "superadmin"
    }

    /**
     * Checks if the given role string represents a Manager or Owner.
     */
    fun isManagerRole(role: String): Boolean {
        val clean = role.lowercase().trim()
        return clean == ROLE_MANAGER || clean == ROLE_OWNER_SINGLE || clean == ROLE_OWNER_MULTI
    }

    /**
     * Checks if the given role string represents Waiter / Service staff.
     */
    fun isWaiterRole(role: String): Boolean {
        val clean = role.lowercase().trim()
        return clean == ROLE_WAITER || clean == ROLE_WAITER_STAFF || clean == ROLE_HEAD_WAITER || clean == "staff"
    }

    /**
     * Checks if the given role string represents Kitchen / Chef staff.
     */
    fun isKitchenRole(role: String): Boolean {
        val clean = role.lowercase().trim()
        return clean == ROLE_CHEF || clean == ROLE_KITCHEN || clean == ROLE_MASTER_CHEF || clean == ROLE_CHEF_STAFF || clean.contains("cook")
    }

    /**
     * Checks if the given role string represents Cashier / Billing staff.
     */
    fun isCashierRole(role: String): Boolean {
        val clean = role.lowercase().trim()
        return clean == ROLE_CASHIER || clean == ROLE_BILLING || clean.contains("cashier") || clean.contains("billing")
    }
}
