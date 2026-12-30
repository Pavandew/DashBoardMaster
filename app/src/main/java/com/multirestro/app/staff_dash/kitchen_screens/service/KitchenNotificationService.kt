package com.multirestro.app.staff_dash.kitchen_screens.service

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.multirestro.app.R
import com.multirestro.app.login.SplashActivity
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.notifications.NotificationHelper
import com.multirestro.app.staff_dash.kitchen_screens.repo.KitchenOrderRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class KitchenNotificationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var sessionManager: SessionManager
    private lateinit var notificationHelper: NotificationHelper
    private val repository = KitchenOrderRepository()
    
    private var lastOrderIds = mutableSetOf<String>()
    private var delayedAlertedOrderIds = mutableSetOf<String>()
    private var isFirstLoad = true
    private var listenerJob: Job? = null

    companion object {
        private const val TAG = "KitchenService"
        private const val NOTIFICATION_ID = 999
        private const val CHANNEL_ID = "kitchen_background_service"
        private const val ACTION_STOP_SERVICE = "STOP_KITCHEN_SERVICE"
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "onCreate: Background service created.")
        sessionManager = SessionManager(this)
        notificationHelper = NotificationHelper(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_SERVICE) {
            Log.i(TAG, "onStartCommand: Stop action received. Killing service.")
            stopForeground(true)
            stopSelf()
            return START_NOT_STICKY
        }

        val managerId = sessionManager.getRestaurantId()
        Log.i(TAG, "onStartCommand: Service triggered for Manager: $managerId")
        
        // 1. Show Foreground Notification (Required for Android 8+)
        val notification = createForegroundNotification()
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ requires explicit service type
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        // 2. Start the Firestore Listener (only if not already running)
        if (managerId.isNotEmpty()) {
            if (listenerJob == null || !listenerJob!!.isActive) {
                startListening(managerId)
            }
        } else {
            Log.w(TAG, "managerId is empty. Stopping service.")
            stopSelf()
        }

        return START_STICKY
    }

    private fun startListening(managerId: String) {
        Log.d(TAG, "startListening: Starting Firestore collectionGroup listener...")
        listenerJob = serviceScope.launch {
            repository.getRealtimeKitchenOrderDetailDatas(managerId).collectLatest { orders ->
                Log.d(TAG, "Received update with ${orders.size} orders.")
                
                if (isFirstLoad) {
                    Log.d(TAG, "First load: caching ${orders.size} existing order IDs.")
                    lastOrderIds.addAll(orders.map { it.orderId })
                    isFirstLoad = false
                    return@collectLatest
                }

                val currentOrderIds = orders.map { it.orderId }.toSet()
                val newOrderIds = currentOrderIds.filter { it !in lastOrderIds }

                if (newOrderIds.isNotEmpty()) {
                    // Check if any of the new orders are actually "New" or "Pending"
                    val actualNewOrders = orders.filter { it.orderId in newOrderIds && 
                            (it.status.equals("New", true) || it.status.equals("Pending", true)) }
                    
                    if (actualNewOrders.isNotEmpty()) {
                        Log.i(TAG, "🔔 NEW ORDER DETECTED in background! Showing alert.")
                        playNotificationSound()
                        
                        val order = actualNewOrders.first()
                        notificationHelper.showNotification(
                            "New Order: ${order.tableName}",
                            "Order #${order.orderId} received. ${order.items.size} items."
                        )
                    }
                }

                // Check for delayed orders (15+ min in unfinished state)
                val delayedOrders = orders.filter { order ->
                    val s = order.status.uppercase()
                    val isUnfinished = s != "COMPLETED" && s != "SERVED" && s != "PAID" && s != "REJECTED" && s != "CANCELLED"
                    val ts = order.timestamp?.toDate()?.time ?: System.currentTimeMillis()
                    val min = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - ts)
                    isUnfinished && min >= 15 && order.orderId !in delayedAlertedOrderIds
                }

                if (delayedOrders.isNotEmpty()) {
                    val delayedOrder = delayedOrders.first()
                    delayedAlertedOrderIds.add(delayedOrder.orderId)
                    Log.w(TAG, "🔥 DELAYED ORDER DETECTED (>15 mins)! Showing urgent alert for Order #${delayedOrder.orderId}")
                    playNotificationSound()

                    val displayId = when {
                        delayedOrder.orderId.contains("-") -> delayedOrder.orderId.substringAfter("-")
                        delayedOrder.orderId.startsWith("#") -> delayedOrder.orderId.substring(1)
                        else -> delayedOrder.orderId.takeLast(4)
                    }

                    val ts = delayedOrder.timestamp
                    val durationMillis = if (ts != null) System.currentTimeMillis() - ts.toDate().time else 0L
                    val min = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(durationMillis)
                    val hr = java.util.concurrent.TimeUnit.MILLISECONDS.toHours(durationMillis)
                    val dy = java.util.concurrent.TimeUnit.MILLISECONDS.toDays(durationMillis)
                    val remMin = min % 60
                    val remHr = hr % 24

                    val timeStr = when {
                        dy > 0 -> if (remHr > 0) "${dy}d ${remHr}h" else "${dy}d"
                        hr > 0 -> if (remMin > 0) "${hr}h ${remMin}m" else "${hr}h"
                        else -> "${min}m"
                    }

                    notificationHelper.showNotification(
                        "🔥 URGENT: Delayed Kitchen Order!",
                        "Order #$displayId for ${delayedOrder.tableName} is $timeStr late!"
                    )
                }

                // Update the tracking set
                lastOrderIds.clear()
                lastOrderIds.addAll(currentOrderIds)
            }
        }
    }

    private fun createForegroundNotification(): Notification {
        val intent = Intent(this, SplashActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, KitchenNotificationService::class.java).apply {
            action = ACTION_STOP_SERVICE
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Using IMPORTANCE_DEFAULT to keep the service stable
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Kitchen Hub Active")
            .setContentText("Monitoring live orders...")
            .setSmallIcon(R.drawable.ic_notifications_24dp)
            .setOngoing(false) // Made non-ongoing so it can be dismissed on Android 13+
            .setContentIntent(pendingIntent)
            .addAction(R.drawable.ic_notifications_24dp, "Stop Monitoring", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Kitchen Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = "Keeps the kitchen order listener running in background"
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun playNotificationSound() {
        try {
            val notificationUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(applicationContext, notificationUri)
            ringtone.play()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play notification sound", e)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Log.w(TAG, "Service onDestroy called. Cancelling scope.")
        super.onDestroy()
        serviceScope.cancel()
    }
}
