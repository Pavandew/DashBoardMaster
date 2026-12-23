package com.multirestro.app.staff_dash.billing_screens.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.notifications.AppNotificationHelper
import com.multirestro.app.staff_dash.billing_screens.model.CashierBillingOrderModel
import com.multirestro.app.staff_dash.billing_screens.repo.CashierBillingRepository
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class CashierSettleViewModel(
    private val repository: CashierBillingRepository = CashierBillingRepository()
) : ViewModel() {

    private val _activeBillingOrder = MutableStateFlow<CashierBillingOrderModel?>(null)
    val activeBillingOrder: StateFlow<CashierBillingOrderModel?> = _activeBillingOrder.asStateFlow()

    private val _settleState = MutableStateFlow<ResourceUiState<String>>(ResourceUiState.Idle)
    val settleState: StateFlow<ResourceUiState<String>> = _settleState.asStateFlow()

    private var selectedPaymentMode = "Cash"
    private var discountAmount = 0.0

    fun setOrder(order: CashierBillingOrderModel) {
        val current = _activeBillingOrder.value
        if (current != null && (current.orderId == order.orderId || (current.docPath.isNotEmpty() && current.docPath == order.docPath))) {
            if (current.items.isNotEmpty()) {
                Log.d("CashierSettleVM", "setOrder: Retaining active order (${current.orderId}) with ${current.items.size} items")
                return
            }
        }

        val cached = CashierBillingRepository.getCachedOrder(order.docPath, order.orderId)
        if (cached != null && cached.items.isNotEmpty()) {
            Log.d("CashierSettleVM", "setOrder: Using repository cached order (${cached.orderId}) with ${cached.items.size} items")
            _activeBillingOrder.value = cached
            return
        }

        Log.d("CashierSettleVM", "setOrder: Setting initial order shell (${order.orderId}), items count=${order.items.size}")
        _activeBillingOrder.value = order
        
        if (order.items.isEmpty() && (order.docPath.isNotEmpty() || order.orderId.isNotEmpty())) {
            loadFullOrderDetails(order.docPath, order.orderId)
        }
    }

    private fun loadFullOrderDetails(docPath: String, orderId: String = "") {
        viewModelScope.launch {
            repository.fetchOrderDetails(docPath, orderId).collect { resource ->
                if (resource is ResourceUiState.Success) {
                    _activeBillingOrder.value = resource.data
                }
            }
        }
    }

    fun setSelectedPaymentMode(mode: String) {
        selectedPaymentMode = mode
    }

    fun getSelectedPaymentMode(): String = selectedPaymentMode

    fun applyDiscount(amount: Double) {
        discountAmount = amount
        val current = _activeBillingOrder.value ?: return
        val newGrandTotal = current.subtotal + current.serviceChargeAmount + current.taxAmount - amount
        _activeBillingOrder.value = current.copy(
            discountAmount = amount,
            grandTotal = newGrandTotal
        )
    }

    fun updateServiceCharge(serviceChargeAmount: Double) {
        val current = _activeBillingOrder.value ?: return
        val newGrandTotal = current.subtotal + serviceChargeAmount + current.taxAmount - current.discountAmount
        _activeBillingOrder.value = current.copy(
            serviceChargeAmount = serviceChargeAmount,
            grandTotal = newGrandTotal
        )
    }

    fun settleAndCompleteOrder(managerId: String) {
        val order = _activeBillingOrder.value ?: return
        viewModelScope.launch {
            try {
                repository.settleOrder(order, selectedPaymentMode, discountAmount).collect { status ->
                    _settleState.value = status
                    
                    if (status is ResourceUiState.Success) {
                        try {
                            val completedDocPath = (status as? ResourceUiState.Success)?.data
                                ?: throw IllegalStateException("Settlement did not return its completed-order path")
                            // Notify Manager (Revenue), Waiter (Table Free), and Billing (Log)
                            AppNotificationHelper.notifyPaymentSuccess(
                                managerId = managerId,
                                orderDocPath = completedDocPath
                            )
                        } catch (e: Exception) {
                            Log.e("CashierSettleVM", "Error sending notifications post payment", e)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e("CashierSettleVM", "settleAndCompleteOrder failed", e)
                _settleState.value = ResourceUiState.Error(e.message ?: "Settlement failed")
            }
        }
    }

    fun confirmPickup() {
        val order = _activeBillingOrder.value ?: return
        viewModelScope.launch {
            try {
                repository.confirmTakeawayPickup(order).collect {
                    _settleState.value = it
                }
            } catch (e: Exception) {
                Log.e("CashierSettleVM", "confirmPickup failed", e)
                _settleState.value = ResourceUiState.Error(e.message ?: "Failed to confirm pickup")
            }
        }
    }
}
