package com.multirestro.app.staff_dash.waiter_screens.table.viewModels

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.multirestro.app.staff_dash.waiter_screens.table.models.*
import com.multirestro.app.staff_dash.waiter_screens.table.repo.OrderTakingRepository
import com.multirestro.app.staff_dash.waiter_screens.table.uistate.ResourceUiState
import com.multirestro.app.notifications.AppNotificationHelper
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.utils.TaxCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Shared ViewModel managing the active order session and cart contents.
 * Scoped to Activity to persist data across ordering fragments.
 */
class OrderTakingViewModel(private val repository: OrderTakingRepository) : ViewModel() {

    companion object {
        private const val TAG = "OrderTakingVM"
    }

    /**
     * Factory to instantiate the ViewModel with required repository.
     */
    class OrderViewModelFactory(private val repository: OrderTakingRepository) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return when {
                modelClass.isAssignableFrom(OrderTakingViewModel::class.java) -> {
                    Log.d(TAG, "Factory: Creating OrderTakingViewModel")
                    OrderTakingViewModel(repository) as T
                }
                modelClass.isAssignableFrom(OrderMenuViewModel::class.java) -> {
                    Log.d(TAG, "Factory: Creating OrderMenuViewModel")
                    OrderMenuViewModel(repository) as T
                }
                else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
            }
        }
    }

    // --- State Observables ---

    private val _cartSummary = MutableStateFlow(CartSummaryState(0, 0))
    /**
     * Observable summary of the cart (total items, total price).
     */
    val cartSummary: StateFlow<CartSummaryState> = _cartSummary.asStateFlow()

    private val _orderUploadStatus = MutableStateFlow<ResourceUiState<String>?>(null)
    /**
     * Tracks the status of the order submission to Firestore.
     */
    val orderUploadStatus: StateFlow<ResourceUiState<String>?> = _orderUploadStatus.asStateFlow()

    private val _originalFoodList = MutableStateFlow<List<FoodItemData>>(emptyList())
    /**
     * The master list of menu items combined with their local quantities (acting as the cart source).
     */
    val originalFoodList: StateFlow<List<FoodItemData>> = _originalFoodList.asStateFlow()

    private val _categories = MutableStateFlow<List<MenuCategoryData>>(emptyList())
    /**
     * Observable list of menu categories for the current restaurant.
     */
    val categories: StateFlow<List<MenuCategoryData>> = _categories.asStateFlow()

    // --- Session Meta Data ---
    var currentTableId: String? = null
    var currentFloorId: String? = null
    var currentTableName: String = ""
    var existingOrderDocId: String? = null
    var existingOrderId: String? = null
    var isViewingCart: Boolean = false
    var lastOrderId: String? = null
    var lastOrderDocPath: String? = null
    var customerName: String = ""
    var customerMobile: String = ""
    var orderType: String = "DINE_IN"
    var selectedPaymentMethod: String = ""

    // --- Data Loading ---

    /**
     * Loads categories and items from Firestore. 
     * Since this ViewModel is activity-scoped, this data stays "warm" across fragments.
     */
    fun loadCatalog(managerId: String?, forceRefresh: Boolean = false) {
        if (managerId.isNullOrEmpty()) return
        
        // If already loading or loaded, don't restart unless forceRefresh is true
        if (!forceRefresh && _categories.value.isNotEmpty() && _originalFoodList.value.isNotEmpty()) {
            Log.d(TAG, "Catalog: Already loaded and active.")
            return
        }

        Log.i(TAG, "Catalog: Fetching menu from Firestore for manager: $managerId")
        
        // 1. Fetch Categories
        viewModelScope.launch {
            repository.getMenuCategories(managerId).collect { 
                Log.d(TAG, "Catalog: Received ${it.size} categories.")
                _categories.value = it 
            }
        }

        // 2. Fetch Food Items
        viewModelScope.launch {
            repository.getFoodMenu(managerId).collect { items ->
                Log.d(TAG, "Catalog: Received ${items.size} items.")
                syncMenuCatalog(items)
            }
        }
    }

    // --- Session Management ---

    /**
     * Prepares the shared session for a specific table.
     */
    fun startOrderSession(tableId: String, floorId: String, tableName: String, status: String, orderDocId: String? = null, orderId: String? = null) {
        Log.i(TAG, "Session: Starting for Table $tableName ($tableId). Status: $status, DocId: $orderDocId")

        // 1. SAFE RETURN FROM CART CHECK:
        // If returning to the EXACT SAME active table session while actively returning from Cart view (isViewingCart == true), preserve cart!
        if (isViewingCart && currentTableId == tableId && _originalFoodList.value.any { it.currentQuantity > 0 }) {
            Log.d(TAG, "Session: Returning to active cart session for $tableId from Cart view. State preserved.")
            isViewingCart = false
            return
        }

        // 2. FRESH ENTRY OR FREE TABLE:
        // If opening a FREE table, reset uncommitted draft items. For OCCUPIED tables, preserve metadata so findAndResumeOrderSession merges existing items.
        val isDifferentTable = !currentTableId.isNullOrEmpty() && currentTableId != tableId
        val isFreeTable = status.uppercase() == "FREE" || (orderDocId.isNullOrEmpty() && status.uppercase() != "OCCUPIED")

        if (isDifferentTable || (isFreeTable && !isViewingCart)) {
            Log.d(TAG, "Session: Fresh or Different table ($tableId, prev: $currentTableId, isFree: $isFreeTable). Clearing previous cart items.")
            currentTableId = tableId
            currentFloorId = floorId
            currentTableName = tableName
            existingOrderDocId = null
            existingOrderId = null
            isViewingCart = false
            clearCart()
            return
        }

        currentTableId = tableId
        currentFloorId = floorId
        currentTableName = tableName
        existingOrderDocId = orderDocId
        existingOrderId = orderId
        isViewingCart = false
    }

    /**
     * Attempts to find an existing active order for the current table in Firestore and applies it instantly.
     */
    fun findAndResumeOrderSession(managerId: String, floorId: String, tableId: String) {
        if (currentTableId == tableId && _originalFoodList.value.any { it.currentQuantity > 0 }) {
            Log.d(TAG, "Session: findAndResumeOrderSession skipped. Local cart already active for $tableId.")
            return
        }

        viewModelScope.launch {
            Log.d(TAG, "Session: Searching Firestore for existing order on $tableId")
            val result = repository.getActiveOrderForTable(managerId, floorId, tableId)
            if (result != null) {
                val (docId, order) = result
                Log.i(TAG, "Session: Found existing order ${order.orderId}. Merging instantly...")
                existingOrderDocId = docId
                existingOrderId = if (order.orderId.isBlank() || order.orderId == docId) null else order.orderId
                applyExistingOrder(order)
            }
        }
    }

    /**
     * Async fetches details of an existing order and populates cart quantities.
     */
    fun resumeOrderSession(managerId: String, floorId: String, tableId: String, orderDocId: String) {
        if (currentTableId == tableId && existingOrderDocId == orderDocId && _originalFoodList.value.any { it.currentQuantity > 0 }) {
            Log.d(TAG, "Session: resumeOrderSession skipped. Local cart already active for $tableId.")
            return
        }

        viewModelScope.launch {
            Log.d(TAG, "Session: Async resuming order from DocId: $orderDocId")

            val existingOrder = repository.getExistingOrder(managerId, floorId, tableId, orderDocId)
            if (existingOrder != null) {
                applyExistingOrder(existingOrder)
            } else {
                Log.e(TAG, "Session: Failed to fetch existing order document.")
            }
        }
    }

    /**
     * Merges an existing order object directly into local cart state with 0ms delay.
     */
    private fun applyExistingOrder(existingOrder: OrderDataModel) {
        Log.i(TAG, "Session: Merging Firestore order data into local state.")
        customerName = existingOrder.customerName
        customerMobile = existingOrder.customerMobile
        orderType = existingOrder.orderType
        currentTableName = existingOrder.tableName.ifEmpty { currentTableName }

        val currentMasterList = _originalFoodList.value.toMutableList()

        for (existingItem in existingOrder.items) {
            val catalogId = existingItem.catalogItemId.ifEmpty { existingItem.itemId }
            val variant = existingItem.variantName
            val targetKey = if (variant.isNotEmpty() && !existingItem.itemId.contains(variant)) "${catalogId}_$variant" else existingItem.itemId

            val matchIndex = currentMasterList.indexOfFirst {
                it.id == existingItem.itemId || it.id == targetKey || (it.catalogItemId == catalogId && it.variantName == variant)
            }

            if (matchIndex != -1) {
                val matched = currentMasterList[matchIndex]
                currentMasterList[matchIndex] = matched.copy(
                    id = targetKey,
                    currentQuantity = maxOf(matched.currentQuantity, existingItem.quantity),
                    previousQuantity = existingItem.orderedQuantity.takeIf { it > 0 } ?: existingItem.quantity,
                    readyQuantity = existingItem.readyQuantity,
                    itemStatus = existingItem.itemStatus,
                    variantName = existingItem.variantName,
                    price = existingItem.price,
                    selectedAddons = existingItem.addonIds,
                    catalogItemId = catalogId,
                    categoryId = existingItem.categoryId.ifEmpty { matched.categoryId }
                )
            } else {
                val baseIndex = currentMasterList.indexOfFirst { it.id == catalogId || it.catalogItemId == catalogId }
                if (baseIndex != -1) {
                    val baseItem = currentMasterList[baseIndex]
                    val newVariantLine = baseItem.copy(
                        id = targetKey,
                        currentQuantity = existingItem.quantity,
                        previousQuantity = existingItem.orderedQuantity.takeIf { it > 0 } ?: existingItem.quantity,
                        readyQuantity = existingItem.readyQuantity,
                        itemStatus = existingItem.itemStatus,
                        variantName = existingItem.variantName,
                        price = existingItem.price,
                        selectedAddons = existingItem.addonIds,
                        catalogItemId = catalogId,
                        categoryId = existingItem.categoryId.ifEmpty { baseItem.categoryId }
                    )
                    currentMasterList.add(newVariantLine)
                } else {
                    val standaloneItem = FoodItemData(
                        id = targetKey,
                        name = existingItem.itemName,
                        price = existingItem.price,
                        imageUrl = "",
                        currentQuantity = existingItem.quantity,
                        previousQuantity = existingItem.orderedQuantity.takeIf { it > 0 } ?: existingItem.quantity,
                        readyQuantity = existingItem.readyQuantity,
                        itemStatus = existingItem.itemStatus,
                        variantName = existingItem.variantName,
                        selectedAddons = existingItem.addonIds,
                        catalogItemId = catalogId,
                        categoryId = existingItem.categoryId
                    )
                    currentMasterList.add(standaloneItem)
                }
            }
        }

        _originalFoodList.value = currentMasterList
        updateTotals()
    }

    // --- Cart Actions ---

    /**
     * Syncs the session's master list with the latest Firestore menu catalog.
     * Crucial: This preserves existing local quantities while adding new items from newly loaded categories.
     */
    fun syncMenuCatalog(list: List<FoodItemData>) {
        if (list.isEmpty()) return
        
        Log.v(TAG, "Cart: Syncing catalog. New list size: ${list.size}")
        
        if (_originalFoodList.value.isEmpty()) {
            Log.d(TAG, "Cart: Initializing master list with ${list.size} items.")
            _originalFoodList.value = list
        } else {
            val activeCartItems = _originalFoodList.value.filter { it.currentQuantity > 0 || it.previousQuantity > 0 }
            val cartById = _originalFoodList.value.associateBy { it.id }

            val syncedList = list.map { newItem ->
                val local = cartById[newItem.id]
                if (local != null) {
                    newItem.copy(
                        id = local.id,
                        catalogItemId = local.catalogItemId.ifEmpty { newItem.id },
                        currentQuantity = local.currentQuantity, 
                        previousQuantity = local.previousQuantity,
                        readyQuantity = local.readyQuantity,
                        itemStatus = local.itemStatus,
                        variantName = local.variantName,
                        price = local.price,
                        selectedAddons = local.selectedAddons
                    )
                } else newItem
            }
            
            // Preserve active variant items (e.g. "item123_Half", "item123_Full") whose IDs are not in the raw catalog list
            val syncedIds = syncedList.map { it.id }.toSet()
            val extraActiveCartItems = activeCartItems.filter { it.id !in syncedIds }
            
            _originalFoodList.value = syncedList + extraActiveCartItems
        }
        updateTotals()
    }

    /**
     * Increments or decrements an item's quantity.
     */
    /**
     * Increments or decrements an item's quantity.
     * If the item has variants, tapping '+' directly on the card adds/increments its default variant line item.
     */
    fun updateItemQuantity(foodId: String, increase: Boolean) {
        Log.v(TAG, "Cart: Updating quantity for $foodId. Increase: $increase")
        val currentList = _originalFoodList.value.toMutableList()
        
        val targetIndex = currentList.indexOfFirst { it.id == foodId }
        val targetItem = if (targetIndex != -1) currentList[targetIndex] else currentList.find { it.catalogItemId == foodId }
        
        if (targetItem == null) return

        if (targetItem.hasVariants && targetItem.variantsList.isNotEmpty()) {
            val defaultVariant = targetItem.variantsList.find { it.isDefault } ?: targetItem.variantsList.first()
            val variantName = if (targetItem.variantName.isNotEmpty()) targetItem.variantName else defaultVariant.variantName
            val variantPrice = if (targetItem.price > 0 && targetItem.variantName.isNotEmpty()) targetItem.price else defaultVariant.price.toInt()
            val catalogId = targetItem.catalogItemId.ifEmpty { targetItem.id }
            val targetVariantId = if (targetItem.id.contains("_")) targetItem.id else "${catalogId}_$variantName"

            val variantIndex = currentList.indexOfFirst { it.id == targetVariantId }
            if (variantIndex != -1) {
                val existingVariant = currentList[variantIndex]
                val minQty = existingVariant.previousQuantity
                val newQty = if (increase) existingVariant.currentQuantity + 1 else maxOf(minQty, existingVariant.currentQuantity - 1)
                currentList[variantIndex] = existingVariant.copy(currentQuantity = newQty)
            } else if (increase) {
                // Zero out uncommitted base item quantity if present
                val baseIdx = currentList.indexOfFirst { it.id == catalogId }
                if (baseIdx != -1) {
                    val base = currentList[baseIdx]
                    if (base.currentQuantity > 0 && base.previousQuantity == 0) {
                        currentList[baseIdx] = base.copy(currentQuantity = 0)
                    }
                }

                val newVariantItem = targetItem.copy(
                    id = targetVariantId,
                    catalogItemId = catalogId,
                    variantName = variantName,
                    price = variantPrice,
                    currentQuantity = 1,
                    previousQuantity = 0,
                    readyQuantity = 0,
                    itemStatus = AppConstants.STATUS_PENDING
                )
                currentList.add(newVariantItem)
            }
            _originalFoodList.value = currentList
            updateTotals()
            return
        }

        // Standard item without variants
        _originalFoodList.value = currentList.map { item ->
            if (item.id == foodId) {
                val minQty = item.previousQuantity
                val newQty = if (increase) item.currentQuantity + 1 else maxOf(minQty, item.currentQuantity - 1)
                item.copy(currentQuantity = newQty)
            } else item
        }
        updateTotals()
    }

    /**
     * Updates an item with specific variants and addons from the customization UI.
     * Supports multiple variant line-items for the same dish (e.g. 1 Full Biryani AND 1 Half Biryani).
     */
    fun setItemCustomization(foodId: String, quantity: Int, variant: String, addons: List<String>, variantPrice: Int? = null) {
        Log.d(TAG, "Cart: Applying customization for $foodId. Qty: $quantity, Variant: $variant")
        val currentList = _originalFoodList.value.toMutableList()
        
        // Resolve true catalog dish ID (e.g. "AnKbks2TUhNgzNHujvFG" from "AnKbks2TUhNgzNHujvFG_Large")
        val baseItem = currentList.find { it.id == foodId || it.catalogItemId == foodId }
        val catalogId = baseItem?.catalogItemId?.ifEmpty { baseItem.id } ?: foodId.substringBefore("_")
        
        val effectiveVariant = if (variant.isEmpty() && baseItem?.hasVariants == true && baseItem.variantsList.isNotEmpty()) {
            val defaultV = baseItem.variantsList.find { it.isDefault } ?: baseItem.variantsList.first()
            defaultV.variantName
        } else variant

        val effectivePrice = variantPrice ?: if (variant.isEmpty() && baseItem?.hasVariants == true && baseItem.variantsList.isNotEmpty()) {
            val defaultV = baseItem.variantsList.find { it.isDefault } ?: baseItem.variantsList.first()
            defaultV.price.toInt()
        } else baseItem?.price ?: 0

        val targetId = if (effectiveVariant.isNotEmpty()) "${catalogId}_$effectiveVariant" else catalogId
        
        // Zero out uncommitted base item quantity if converting to a specific variant
        if (effectiveVariant.isNotEmpty()) {
            val baseIndex = currentList.indexOfFirst { it.id == catalogId }
            if (baseIndex != -1) {
                val base = currentList[baseIndex]
                if (base.currentQuantity > 0 && base.previousQuantity == 0) {
                    currentList[baseIndex] = base.copy(currentQuantity = 0)
                }
            }
        }

        val existingIndex = currentList.indexOfFirst { 
            it.id == targetId || (it.catalogItemId == catalogId && it.variantName == effectiveVariant && effectiveVariant.isNotEmpty()) 
        }

        if (existingIndex != -1) {
            val existing = currentList[existingIndex]
            val newQuantity = existing.currentQuantity + quantity
            currentList[existingIndex] = existing.copy(
                id = targetId,
                catalogItemId = catalogId,
                currentQuantity = newQuantity,
                variantName = effectiveVariant,
                selectedAddons = addons,
                price = effectivePrice
            )
        } else {
            val newVariantItem = FoodItemData(
                id = targetId,
                catalogItemId = catalogId,
                name = baseItem?.name ?: "",
                price = effectivePrice,
                imageUrl = baseItem?.imageUrl ?: "",
                categoryId = baseItem?.categoryId ?: "",
                categoryName = baseItem?.categoryName ?: "",
                isVeg = baseItem?.isVeg ?: true,
                variantName = effectiveVariant,
                selectedAddons = addons,
                currentQuantity = quantity,
                previousQuantity = 0,
                readyQuantity = 0,
                itemStatus = AppConstants.STATUS_PENDING,
                hasVariants = baseItem?.hasVariants ?: true,
                variantsList = baseItem?.variantsList ?: emptyList(),
                availableAddons = baseItem?.availableAddons ?: emptyList()
            )
            currentList.add(newVariantItem)
        }
        
        _originalFoodList.value = currentList
        updateTotals()
    }

    /**
     * Resets all quantities to zero.
     */
    fun clearCart() {
        Log.i(TAG, "Cart: Resetting all item quantities to zero.")
        val baseItemsOnly = _originalFoodList.value
            .filter { it.catalogItemId.isEmpty() || it.catalogItemId == it.id }
            .map { it.copy(currentQuantity = 0, previousQuantity = 0, readyQuantity = 0, variantName = "", selectedAddons = emptyList()) }
        _originalFoodList.value = baseItemsOnly
        updateTotals()
    }

    /**
     * Recalculates total quantity and grand price for the cart summary.
     */
    private fun updateTotals() {
        val active = _originalFoodList.value.filter { it.currentQuantity > 0 }
        val totalQty = active.sumOf { it.currentQuantity }
        val totalPrice = active.sumOf { it.price * it.currentQuantity }
        Log.v(TAG, "Totals: Items: $totalQty, Value: ₹$totalPrice")
        _cartSummary.value = CartSummaryState(totalQty, totalPrice)
    }

    // --- Order Submission ---

    /**
     * Finalizes the cart and pushes it to Firestore.
     */
    fun submitActiveOrderToKitchen(
        managerId: String?,
        floorId: String?,
        tableId: String?,
        notes: String,
        initialStatus: String = "PENDING",
        waiterId: String = "",
        sessionManager: SessionManager? = null
    ) {
        val activeItems = _originalFoodList.value.filter { it.currentQuantity > 0 }
        if (activeItems.isEmpty()) {
            Log.w(TAG, "Submission: Blocked. Cart is empty.")
            return
        }

        val hasNewItems = activeItems.any { it.currentQuantity > it.previousQuantity }
        val isPaidSubmission = initialStatus.equals("PAID", ignoreCase = true) || initialStatus.equals("COMPLETED", ignoreCase = true)
        val targetOrderStatus = if (isPaidSubmission) "PAID" else if (hasNewItems) AppConstants.STATUS_PENDING else initialStatus

        Log.i(TAG, "Submission: Placing order for $currentTableName. Target Status: $targetOrderStatus, HasNewItems: $hasNewItems")

        val payload = activeItems.map { item ->
            val isNewAddition = item.currentQuantity > item.previousQuantity
            val effectiveStatus = if (isNewAddition && !isPaidSubmission) AppConstants.STATUS_PENDING else item.itemStatus
            OrderItemModel(
                itemId = item.id, 
                catalogItemId = item.catalogItemId,
                categoryId = item.categoryId,
                addonIds = item.selectedAddons,
                itemName = item.name, 
                variantName = item.variantName, 
                price = item.price, 
                quantity = item.currentQuantity, 
                rowTotal = item.price * item.currentQuantity, 
                orderedQuantity = item.previousQuantity, 
                readyQuantity = item.readyQuantity,
                itemStatus = effectiveStatus
            ) 
        }
        
        val finalOrderId = existingOrderId ?: "#ORD-${(1000..9999).random()}"
        lastOrderId = finalOrderId

        val subtotal = _cartSummary.value.totalPrice.toDouble()
        val taxCalculator = sessionManager?.let { TaxCalculator(it) }
        val taxInfo = taxCalculator?.calculateTax(subtotal)
        val calculatedGst = taxInfo?.taxAmount ?: 0.0
        val calculatedGrandTotal = taxInfo?.grandTotal ?: subtotal

        val orderData = OrderDataModel(
            orderId = finalOrderId, 
            tableId = currentTableId ?: "",
            floorId = currentFloorId ?: "",
            tableName = currentTableName, 
            customerName = customerName, 
            customerMobile = customerMobile, 
            orderType = orderType, 
            items = payload, 
            specialNotes = notes, 
            subtotal = subtotal, 
            gst = calculatedGst, 
            grandTotal = calculatedGrandTotal, 
            orderStatus = targetOrderStatus, 
            paymentMethod = if (selectedPaymentMethod.isNotEmpty()) selectedPaymentMethod else if (isPaidSubmission) "Cash" else "", 
            restaurantId = managerId ?: "", 
            waiterId = waiterId,
            orderSource = "WAITER",
            orderedBy = sessionManager?.getUserName() ?: "Staff"
        )

        viewModelScope.launch {
            Log.d(TAG, "Submission: Uploading to Firebase path...")
            repository.sendOrderToFirebaseKitchen(managerId, floorId, tableId, orderData, existingOrderDocId)
                .catch { e -> 
                    Log.e(TAG, "Submission: Firestore error", e)
                    _orderUploadStatus.value = ResourceUiState.Error(e.message ?: "Firestore failure") 
                }
                .collect { status ->
                    // Map results for UI observation, preserving the Doc Path string on success
                    val uiStatus = when(status) {
                        is ResourceUiState.Success -> ResourceUiState.Success(status.data)
                        is ResourceUiState.Error -> ResourceUiState.Error(status.message)
                        is ResourceUiState.Loading -> ResourceUiState.Loading
                        else -> ResourceUiState.Idle
                    }
                    _orderUploadStatus.value = uiStatus as ResourceUiState<String>
                    
                    if (status is ResourceUiState.Success && managerId != null) {
                        Log.i(TAG, "Submission: Successful. Saved at: ${status.data}")
                        lastOrderDocPath = status.data
                        // Mark currently sent quantities as "previous" to avoid re-notifying chef for same count
                        _originalFoodList.value = _originalFoodList.value.map { it.copy(previousQuantity = it.currentQuantity) }
                        notifyChef(managerId, status.data)
                    }
                }
        }
    }

    /**
     * Triggers notifications and logs history for the kitchen staff.
     */
    private suspend fun notifyChef(managerId: String, docPath: String) {
        AppNotificationHelper.notifyKitchenOfNewOrder(managerId, docPath)
    }

    // --- Helper Utilities ---
    fun setCustomerDetails(name: String, phone: String, type: String) { customerName = name; customerMobile = phone; orderType = type }
    fun hasPrefilledCustomerDetails(): Boolean = customerName.trim().isNotEmpty() || customerMobile.trim().isNotEmpty()
    fun setPaymentMethod(method: String) { selectedPaymentMethod = method }
    fun resetUploadStatus() { _orderUploadStatus.value = null }
}
