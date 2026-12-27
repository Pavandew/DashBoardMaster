package com.multirestro.app.manager_single_res_dash.repo

import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.AddressInfo
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.BillingPrinterSettings
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.OwnerProfile
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.RegistrationDataModel
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.RestaurantProfile
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.ServiceChargeSettings
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.TaxSettings
import com.multirestro.app.manager_single_res_dash.registration_form_screen.model.UpiSettings
import com.multirestro.app.utils.RestaurantPathHelper
import kotlinx.coroutines.tasks.await

class RestaurantDetailsRepository {

    /**
     * Fetches restaurant profile details using RestaurantPathHelper (`restaurants/{id}`).
     * Implements resilient type-coercion fallback if Firestore document contains field type mismatches.
     */
    suspend fun getRestaurantDetails(ownerUid: String): Result<RegistrationDataModel?> {
        return try {
            Log.d("ResDetailsRepo", "Fetching details for ownerUid/restaurantId: $ownerUid")
            val docRef = RestaurantPathHelper.getRestaurantDocRef(ownerUid)
            val doc = docRef.get().await()

            if (!doc.exists()) {
                Log.w("ResDetailsRepo", "No restaurant data found at path: ${docRef.path}")
                return Result.success(null)
            }

            val details = try {
                doc.toObject(RegistrationDataModel::class.java)
            } catch (e: Exception) {
                Log.w("ResDetailsRepo", "Standard toObject() mapping encountered document field type mismatch (${e.message}). Executing resilient type-coercion parser...")
                mapDocumentSnapshotToRegistrationData(doc)
            }

            if (details != null) {
                Log.i("ResDetailsRepo", "Data successfully fetched from path: ${docRef.path}")
            }
            Result.success(details)
        } catch (e: Exception) {
            Log.e("ResDetailsRepo", "Error fetching restaurant details for: $ownerUid", e)
            Result.failure(e)
        }
    }

    private fun mapDocumentSnapshotToRegistrationData(doc: DocumentSnapshot): RegistrationDataModel {
        val data = doc.data ?: return RegistrationDataModel()

        val ownerMap = data["ownerProfile"] as? Map<*, *>
        val resMap = data["restaurantProfile"] as? Map<*, *>
        val addrMap = data["addressInfo"] as? Map<*, *>
        val taxMap = data["taxSettings"] as? Map<*, *>
        val billingMap = data["billingPrinterSettings"] as? Map<*, *>
        val serviceMap = data["serviceChargeSettings"] as? Map<*, *>
        val upiMap = data["upiSettings"] as? Map<*, *>

        val ownerProfile = OwnerProfile(
            ownerFullName = ownerMap?.get("ownerFullName")?.toString() ?: "",
            ownerEmail = ownerMap?.get("ownerEmail")?.toString() ?: "",
            ownerMobile = ownerMap?.get("ownerMobile")?.toString() ?: ""
        )

        val restaurantProfile = RestaurantProfile(
            restaurantName = resMap?.get("restaurantName")?.toString() ?: (data["restaurantName"]?.toString() ?: ""),
            businessType = resMap?.get("businessType")?.toString() ?: "",
            legalName = resMap?.get("legalName")?.toString() ?: "",
            displayName = resMap?.get("displayName")?.toString() ?: "",
            seatingCapacity = resMap?.get("seatingCapacity")?.toString() ?: "—",
            openDays = resMap?.get("openDays")?.toString() ?: "7 / 7",
            timezone = resMap?.get("timezone")?.toString() ?: "Asia/Kolkata"
        )

        val addressInfo = AddressInfo(
            address = addrMap?.get("address")?.toString() ?: "",
            landmark = addrMap?.get("landmark")?.toString() ?: "",
            pinCode = addrMap?.get("pinCode")?.toString() ?: "",
            city = addrMap?.get("city")?.toString() ?: "",
            state = addrMap?.get("state")?.toString() ?: "",
            country = addrMap?.get("country")?.toString() ?: "India",
            contactNumber = addrMap?.get("contactNumber")?.toString() ?: "",
            contactEmail = addrMap?.get("contactEmail")?.toString() ?: "",
            whatsappNumber = addrMap?.get("whatsappNumber")?.toString() ?: "",
            website = addrMap?.get("website")?.toString() ?: ""
        )

        val taxSettings = TaxSettings(
            chargeTaxOnBills = taxMap?.get("chargeTaxOnBills") as? Boolean ?: false,
            defaultTaxRate = (taxMap?.get("defaultTaxRate") as? Number)?.toDouble() ?: 5.0,
            gstNumber = taxMap?.get("gstNumber")?.toString() ?: "",
            panNumber = taxMap?.get("panNumber")?.toString() ?: "",
            fssaiNumber = taxMap?.get("fssaiNumber")?.toString() ?: "",
            fssaiExpiryDate = taxMap?.get("fssaiExpiryDate")?.toString() ?: "",
            taxLabel = taxMap?.get("taxLabel")?.toString() ?: "GST",
            priceIncludesTax = taxMap?.get("priceIncludesTax") as? Boolean ?: false
        )

        val billingPrinterSettings = BillingPrinterSettings(
            currency = billingMap?.get("currency")?.toString() ?: "₹ - Indian Rupee (INR)",
            currencySymbol = billingMap?.get("currencySymbol")?.toString() ?: "₹",
            language = billingMap?.get("language")?.toString() ?: "English",
            invoicePrefix = billingMap?.get("invoicePrefix")?.toString() ?: "INV-",
            startingInvoiceNumber = billingMap?.get("startingInvoiceNumber")?.toString() ?: "1",
            printSize = billingMap?.get("printSize")?.toString() ?: "80 mm thermal",
            restaurantLogoUri = billingMap?.get("restaurantLogoUri")?.toString(),
            showLogoOnReceipts = billingMap?.get("showLogoOnReceipts") as? Boolean ?: true,
            customHeaderTagline = billingMap?.get("customHeaderTagline")?.toString() ?: "",
            customFooterMessage = billingMap?.get("customFooterMessage")?.toString() ?: "Thank You Visit Again",
            showGstin = billingMap?.get("showGstin") as? Boolean ?: true,
            showFssai = billingMap?.get("showFssai") as? Boolean ?: true,
            showCustomerInfo = billingMap?.get("showCustomerInfo") as? Boolean ?: true
        )

        val serviceChargeSettings = ServiceChargeSettings(
            enabled = serviceMap?.get("enabled") as? Boolean ?: true,
            percent = (serviceMap?.get("percent") as? Number)?.toDouble() ?: 5.0,
            label = serviceMap?.get("label")?.toString() ?: "Service Charge",
            dineInOnly = serviceMap?.get("dineInOnly") as? Boolean ?: false,
            applyTax = serviceMap?.get("applyTax") as? Boolean ?: false
        )

        val upiSettings = UpiSettings(
            upiId = upiMap?.get("upiId")?.toString() ?: "",
            upiQrUrl = upiMap?.get("upiQrUrl")?.toString() ?: ""
        )

        return RegistrationDataModel(
            ownerProfile = ownerProfile,
            restaurantProfile = restaurantProfile,
            addressInfo = addressInfo,
            taxSettings = taxSettings,
            billingPrinterSettings = billingPrinterSettings,
            serviceChargeSettings = serviceChargeSettings,
            upiSettings = upiSettings,
            ownerUid = doc.getString("ownerUid") ?: "",
            restaurantId = doc.getString("restaurantId") ?: doc.id
        )
    }
}
