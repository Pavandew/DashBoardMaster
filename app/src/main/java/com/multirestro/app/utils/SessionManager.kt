package com.multirestro.app.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.google.firebase.firestore.FirebaseFirestore
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.RegistrationDataModel
import com.google.gson.Gson
import org.json.JSONArray

class SessionManager(context: Context) {

    companion object {
        private const val TAG = "SessionManager"
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences(AppConstants.PREF_NAME, Context.MODE_PRIVATE)

    // Portal Section Control Layer
    fun setSelectedPortal(portal: String) {
        Log.d(TAG, "setSelectedPortal: $portal")
        prefs.edit { putString(AppConstants.KEY_SELECTED_PORTAL, portal) }
    }

    fun getSelectedPortal(): String {
        val portal = prefs.getString(AppConstants.KEY_SELECTED_PORTAL, "") ?: ""
        Log.d(TAG, "getSelectedPortal: $portal")
        return portal
    }

    // MAIN LOGIN SESSION AUTHORIZATION CONTROLS
    /**
     * Set Login session states.
     * By adding `= ""` to staffId, Kotlin makes it OPTIONAL.
     * Manager and Master screens can keep calling 4 parameters without breaking!
     */
    fun setLogin(
        uid: String,
        role: String,
        mobile: String,
        name: String,
        staffId: String = "",
        staffDocId: String = ""
    ) {
        Log.d(TAG, "setLogin: uid=$uid, role=$role, mobile=$mobile, name=$name, staffId=$staffId, staffDocId=$staffDocId")
        
        // Purge any stale user/restaurant session cache keys before writing new session
        prefs.edit {
            remove(AppConstants.KEY_RESTAURANT_ID)
            remove(AppConstants.KEY_RESTAURANT_NAME)
            remove(AppConstants.KEY_RESTAURANT_DETAILS)
            remove(AppConstants.KEY_REGISTRATION_DRAFT)
            remove(AppConstants.KEY_PERMISSIONS)
            remove(AppConstants.KEY_IS_RESTAURANT_SETUP)
            remove("restaurantLogoUrl")
        }

        prefs.edit {
            putBoolean(AppConstants.KEY_IS_LOGGED_IN, true)
                .putString(AppConstants.KEY_UID, uid)
                .putString(AppConstants.KEY_ROLE, role)
                .putString(AppConstants.KEY_MOBILE, mobile)
                .putString(AppConstants.KEY_NAME, name)

            if (staffId.isNotEmpty()) {
                putString(AppConstants.KEY_STAFF_ID, staffId)
            } else {
                remove(AppConstants.KEY_STAFF_ID)
            }
            if (staffDocId.isNotEmpty()) {
                putString(AppConstants.KEY_STAFF_DOC_ID, staffDocId)
            } else {
                remove(AppConstants.KEY_STAFF_DOC_ID)
            }
        }
    }
    fun isLoggedIn(): Boolean {
        val loggedIn = prefs.getBoolean(AppConstants.KEY_IS_LOGGED_IN, false)
        Log.d(TAG, "isLoggedIn: $loggedIn")
        return loggedIn
    }

    // 🛡️ REUSABLE EXPLICIT FIELD CACHE METHODS
    fun getUid(): String {
        val uid = prefs.getString(AppConstants.KEY_UID, "") ?: ""
        Log.d(TAG, "getUid: $uid")
        return uid
    }

    fun getRole(): String {
        val role = prefs.getString(AppConstants.KEY_ROLE, "") ?: ""
        Log.d(TAG, "getRole: $role")
        return role
    }

    //  Pulls cached Staff ID mapping profiles
    fun getStaffId(): String {
        val staffId = prefs.getString(AppConstants.KEY_STAFF_ID, "") ?: ""
        Log.d(TAG, "getStaffId: $staffId")
        return staffId
    }

    fun getStaffDocId(): String {
        val id = prefs.getString(AppConstants.KEY_STAFF_DOC_ID, "") ?: ""
        Log.d(TAG, "getStaffDocId: $id")
        return id
    }

    // Added to resolve SplashActivity log compilation mapping requirements
    fun getUserName(): String? {
        val name = prefs.getString(AppConstants.KEY_NAME, null)
        Log.d(TAG, "getUserName: $name")
        return name
    }

    fun saveUserName(name: String) {
        Log.d(TAG, "saveUserName: $name")
        prefs.edit { putString(AppConstants.KEY_NAME, name) }
    }

    // Added to resolve SplashActivity log compilation mapping requirements
    fun getPhone(): String? {
        val mobile = prefs.getString(AppConstants.KEY_MOBILE, null)
        Log.d(TAG, "getMobile: $mobile")
        return mobile
    }

    fun saveRestaurantId(restaurantId: String) {
        Log.d(TAG, "saveRestaurantId: $restaurantId")
        prefs.edit { putString(AppConstants.KEY_RESTAURANT_ID, restaurantId) }
    }

    fun getRestaurantId(): String {
        val id = prefs.getString(AppConstants.KEY_RESTAURANT_ID, "") ?: ""
        val uid = getUid()
        val finalId = when {
            id.isNotEmpty() -> id
            uid.isNotEmpty() -> uid
            else -> ""
        }
        Log.d(TAG, "getRestaurantId: $finalId (cached: '$id', fallback uid: '$uid')")
        return finalId
    }

    fun saveRestaurantName(name: String) {
        Log.d(TAG, "saveRestaurantName: $name")
        prefs.edit { putString(AppConstants.KEY_RESTAURANT_NAME, name) }
    }

    fun getRestaurantName(): String {
        val name = prefs.getString(AppConstants.KEY_RESTAURANT_NAME, "") ?: ""
        Log.d(TAG, "getRestaurantName: $name")
        return name
    }

    fun fetchAndCacheRestaurantName(onComplete: ((String) -> Unit)? = null) {
        val cached = getRestaurantName()
        if (cached.isNotEmpty()) {
            onComplete?.invoke(cached)
            return
        }

        val resId = getRestaurantId()
        if (resId.isEmpty()) {
            onComplete?.invoke("")
            return
        }

        FirebaseFirestore.getInstance()
            .collection(AppConstants.COLLECTION_RESTAURANTS)
            .document(resId)
            .get()
            .addOnSuccessListener { doc ->
                if (doc != null && doc.exists()) {
                    val name = doc.getString(AppConstants.FIELD_RESTAURANT_NAME)
                        ?: doc.getString("name")
                        ?: ""
                    if (name.isNotEmpty()) {
                        saveRestaurantName(name)
                        onComplete?.invoke(name)
                    } else {
                        onComplete?.invoke("")
                    }
                } else {
                    onComplete?.invoke("")
                }
            }
            .addOnFailureListener {
                onComplete?.invoke("")
            }
    }

    fun saveRestaurantLogoUrl(logoUrl: String) {
        Log.d(TAG, "saveRestaurantLogoUrl: $logoUrl")
        if (logoUrl.startsWith("http://") || logoUrl.startsWith("https://")) {
            prefs.edit { putString("restaurantLogoUrl", logoUrl) }
        } else {
            prefs.edit { remove("restaurantLogoUrl") }
        }
    }

    fun getRestaurantLogoUrl(): String {
        val url = prefs.getString("restaurantLogoUrl", "") ?: ""
        if (url.startsWith("http://") || url.startsWith("https://")) return url

        val cachedDetails = getCachedRestaurantDetails()
        val logo = cachedDetails?.restaurantLogoUri ?: cachedDetails?.billingPrinterSettings?.restaurantLogoUri ?: ""
        return if (logo.startsWith("http://") || logo.startsWith("https://")) logo else ""
    }

    fun saveRestaurantDetails(data: RegistrationDataModel) {
        val json = Gson().toJson(data)
        Log.d(TAG, "saveRestaurantDetails: Restaurant data cached")
        val logo = data.restaurantLogoUri ?: data.billingPrinterSettings.restaurantLogoUri ?: ""
        prefs.edit {
            putString(AppConstants.KEY_RESTAURANT_DETAILS, json)
            putLong("key_restaurant_details_last_fetch", System.currentTimeMillis())
            if (logo.startsWith("http://") || logo.startsWith("https://")) {
                putString("restaurantLogoUrl", logo)
            } else {
                remove("restaurantLogoUrl")
            }
        }
    }

    fun isRestaurantDetailsCacheValid(maxAgeMs: Long = 5 * 60 * 1000L): Boolean {
        val json = prefs.getString(AppConstants.KEY_RESTAURANT_DETAILS, null) ?: return false
        val lastFetch = prefs.getLong("key_restaurant_details_last_fetch", 0L)
        return (System.currentTimeMillis() - lastFetch) < maxAgeMs
    }

    fun getCachedRestaurantDetails(): RegistrationDataModel? {
        val json = prefs.getString(AppConstants.KEY_RESTAURANT_DETAILS, null)
        return if (json != null) {
            Log.d(TAG, "getCachedRestaurantDetails: Returning cached data")
            Gson().fromJson(json, RegistrationDataModel::class.java)
        } else {
            Log.d(TAG, "getCachedRestaurantDetails: No cached data found")
            null
        }
    }

    // 🏗️ RESTAURANT SETUP CONTROL
    fun setRestaurantSetup(isSetup: Boolean) {
        Log.i(TAG, "setRestaurantSetup: Updating status to $isSetup")
        prefs.edit { putBoolean(AppConstants.KEY_IS_RESTAURANT_SETUP, isSetup) }
    }

    fun isRestaurantSetup(): Boolean {
        val isSetup = prefs.getBoolean(AppConstants.KEY_IS_RESTAURANT_SETUP, false)
        Log.d(TAG, "isRestaurantSetup: $isSetup")
        return isSetup
    }

    // 📝 REGISTRATION DRAFT PERSISTENCE
    fun saveRegistrationDraft(data: RegistrationDataModel) {
        val json = Gson().toJson(data)
        Log.d(TAG, "saveRegistrationDraft: Data cached locally")
        prefs.edit { putString(AppConstants.KEY_REGISTRATION_DRAFT, json) }
    }

    fun getRegistrationDraft(): RegistrationDataModel? {
        val json = prefs.getString(AppConstants.KEY_REGISTRATION_DRAFT, null)
        return if (json != null) {
            Log.d(TAG, "getRegistrationDraft: Draft found and restored")
            Gson().fromJson(json, RegistrationDataModel::class.java)
        } else {
            Log.d(TAG, "getRegistrationDraft: No local draft found")
            null
        }
    }

    fun clearRegistrationDraft() {
        Log.d(TAG, "clearRegistrationDraft: Local cache cleared")
        prefs.edit { remove(AppConstants.KEY_REGISTRATION_DRAFT) }
    }

    // 💳 UPI & PAYMENT SETTINGS PERSISTENCE
    fun saveUpiDetails(upiId: String, upiQrUrl: String) {
        Log.d(TAG, "saveUpiDetails: upiId=$upiId, upiQrUrl=$upiQrUrl")
        prefs.edit {
            putString(AppConstants.KEY_UPI_ID, upiId)
            putString(AppConstants.KEY_UPI_QR_URL, upiQrUrl)
        }
    }

    fun getUpiId(): String {
        return prefs.getString(AppConstants.KEY_UPI_ID, "") ?: ""
    }

    fun getUpiQrUrl(): String {
        return prefs.getString(AppConstants.KEY_UPI_QR_URL, "") ?: ""
    }

    // 🧾 SERVICE CHARGE SETTINGS PERSISTENCE
    fun saveServiceChargeSettings(
        enabled: Boolean,
        percent: Double,
        label: String,
        dineInOnly: Boolean,
        applyTax: Boolean
    ) {
        Log.d(TAG, "saveServiceChargeSettings: enabled=$enabled, percent=$percent, label=$label, dineInOnly=$dineInOnly, applyTax=$applyTax")
        prefs.edit {
            putBoolean(AppConstants.KEY_SERVICE_CHARGE_ENABLED, enabled)
            putFloat(AppConstants.KEY_SERVICE_CHARGE_PERCENT, percent.toFloat())
            putString(AppConstants.KEY_SERVICE_CHARGE_LABEL, label)
            putBoolean(AppConstants.KEY_SERVICE_CHARGE_DINE_IN_ONLY, dineInOnly)
            putBoolean(AppConstants.KEY_SERVICE_CHARGE_APPLY_TAX, applyTax)
        }
    }

    fun isServiceChargeEnabled(): Boolean = prefs.getBoolean(AppConstants.KEY_SERVICE_CHARGE_ENABLED, true)
    fun getServiceChargePercent(): Double = prefs.getFloat(AppConstants.KEY_SERVICE_CHARGE_PERCENT, 5.0f).toDouble()
    fun getServiceChargeLabel(): String = prefs.getString(AppConstants.KEY_SERVICE_CHARGE_LABEL, "Service Charge") ?: "Service Charge"
    fun isServiceChargeDineInOnly(): Boolean = prefs.getBoolean(AppConstants.KEY_SERVICE_CHARGE_DINE_IN_ONLY, false)
    fun isServiceChargeApplyTax(): Boolean = prefs.getBoolean(AppConstants.KEY_SERVICE_CHARGE_APPLY_TAX, false)

    // 🏷️ TAX (GST / VAT) RATE SETTINGS
    fun saveTaxSettings(
        enabled: Boolean,
        rate: Double,
        label: String,
        priceIncludesTax: Boolean
    ) {
        Log.d(TAG, "saveTaxSettings: enabled=$enabled, rate=$rate, label=$label, inclusive=$priceIncludesTax")
        prefs.edit {
            putBoolean(AppConstants.KEY_TAX_ENABLED, enabled)
            putFloat(AppConstants.KEY_GST_RATE, rate.toFloat())
            putString(AppConstants.KEY_TAX_LABEL, label)
            putBoolean(AppConstants.KEY_TAX_PRICE_INCLUSIVE, priceIncludesTax)
        }
    }

    fun saveGstRate(rate: Double) {
        prefs.edit { putFloat(AppConstants.KEY_GST_RATE, rate.toFloat()) }
    }

    fun isTaxEnabled(): Boolean = prefs.getBoolean(AppConstants.KEY_TAX_ENABLED, true)
    fun getGstRate(): Double = prefs.getFloat(AppConstants.KEY_GST_RATE, 5.0f).toDouble()
    fun getTaxLabel(): String = prefs.getString(AppConstants.KEY_TAX_LABEL, "GST") ?: "GST"
    fun isPriceIncludesTax(): Boolean = prefs.getBoolean(AppConstants.KEY_TAX_PRICE_INCLUSIVE, false)

    // Manager Security PIN
    fun saveManagerPin(pin: String) {
        Log.d(TAG, "saveManagerPin: Saving new 4-digit manager PIN")
        prefs.edit { putString("key_manager_pin", pin) }
    }

    fun getManagerPin(): String {
        return prefs.getString("key_manager_pin", "1234") ?: "1234"
    }

    // 🛡️ NEW: DYNAMIC PERMISSIONS ARRAY LIST CACHE CONTROL LOGIC
    /**
     * Serializes employee custom permissions string arrays into JSON formatting
     * and stores them directly into localized SharedPreferences strings values.
     */
    fun savePermissions(permission: List<String>) {
        Log.d(TAG, "savePermissions: Serializing access matrix: $permission")
        val jsonArray = JSONArray(permission)
        prefs.edit{ putString(AppConstants.KEY_PERMISSIONS, jsonArray.toString()) }
    }
    /**
     * Pulls the stored JSON authorization keys string array container, unpacks it,
     * and returns a standard type-safe Kotlin String List.
     */
    fun getPermissions(): List<String> {
        val jsonStr = prefs.getString(AppConstants.KEY_PERMISSIONS, null) ?: return emptyList()
        return try {
            val jsonArray = JSONArray(jsonStr)
            val list = mutableListOf<String>()
            for (i in 0 until jsonArray.length()) {
                list.add(jsonArray.getString(i))
            }
            Log.d(TAG, "getPermissions: Unpacked active authorization list keys: $list")
            list
        } catch (e: Exception) {
            Log.e(TAG, "getPermissions: Structural evaluation exception caught parsing json permission string", e)
            emptyList()
        }
    }

    /**
     * Direct one-line utility validation helper checker.
     * Pass an expected access string key (e.g. "menu_access") to verify permissions quickly.
     */
    fun hasPermission(permissionKey: String): Boolean {
        val currentPermissions = getPermissions()
        val hasAccess = currentPermissions.contains(permissionKey)
        Log.d(TAG, "🔒 Rule Check: Verifying target boundary access mapping context [Key: $permissionKey | Result: $hasAccess]")
        return hasAccess
    }

    // 🗑️ SESSION TERMINATION CONTROL UTILITIES
    fun logout() {
        Log.d(TAG, "logout: Wiping all local user and restaurant session credentials")
        val selectedPortal = getSelectedPortal()
        prefs.edit {
            clear()
        }
        if (selectedPortal.isNotEmpty()) {
            setSelectedPortal(selectedPortal)
        }
    }
}
