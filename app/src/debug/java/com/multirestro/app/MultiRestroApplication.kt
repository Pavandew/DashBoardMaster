package com.multirestro.app

import android.app.Application
import android.util.Log
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions

class MultiRestroApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        try {
            val appCheck = FirebaseAppCheck.getInstance()
            appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
            // Disable background token auto-refresh retries in debug mode to eliminate 5-second attestation timeout delays
            appCheck.setTokenAutoRefreshEnabled(false)
        } catch (e: Exception) {
            Log.w("MultiRestroApp", "AppCheck debug init notice: ${e.message}")
        }

        BuildConfig.FIREBASE_EMULATOR_HOST.takeIf(String::isNotBlank)?.let { host ->
            FirebaseAuth.getInstance().useEmulator(host, 9099)
            FirebaseFirestore.getInstance().useEmulator(host, 18655)
            FirebaseFunctions.getInstance().useEmulator(host, 5001)
        }
    }
}
