package com.multirestro.app.staff_dash.kitchen_screens.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.staff_dash.kitchen_screens.model.KitchenOrderDetailData
import com.multirestro.app.staff_dash.kitchen_screens.repo.KitchenOrderRepository
import com.multirestro.app.staff_dash.kitchen_screens.uistate.KitchenOrderUiState
import com.multirestro.app.staff_dash.waiter_screens.table.models.TableFilterData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/**
 * ViewModel for managing the kitchen's main order list and workstation feed.
 * Handles dual context: New Order Log and Active Workstation.
 */
class KitchenOrderViewModel(private val repository: KitchenOrderRepository = KitchenOrderRepository()) : ViewModel() {

    companion object {
        private const val TAG = "KitchenOrderVM"
    }

    private val _rawOrders = MutableStateFlow<List<KitchenOrderDetailData>>(emptyList())
    private val _selectedStatusFilter = MutableStateFlow("All")
    private val _selectedTypeFilter = MutableStateFlow("All")
    private val _searchQuery = MutableStateFlow("")
    private val _isWorkstationContext = MutableStateFlow(false)
    private val _error = MutableStateFlow<Throwable?>(null)
    private val _isLoading = MutableStateFlow(false)
    private val _isRefreshing = MutableStateFlow(false)
    private var collectionJob: kotlinx.coroutines.Job? = null

    val selectedStatusFilter: StateFlow<String> = _selectedStatusFilter.asStateFlow()
    val selectedTypeFilter: StateFlow<String> = _selectedTypeFilter.asStateFlow()

    private data class EngineState(
        val isWorkstation: Boolean,
        val isLoading: Boolean,
        val isRefreshing: Boolean,
        val error: Throwable?
    )

    /**
     * Reactive pipeline that fuses the raw Firestore stream with local UI filters (Search, Status, Role).
     */
    val uiState: StateFlow<KitchenOrderUiState> = combine(
        _rawOrders,
        _selectedStatusFilter,
        _selectedTypeFilter,
        _searchQuery,
        combine(_isWorkstationContext, _isLoading, _isRefreshing, _error) { workstation, loading, refreshing, error ->
            EngineState(workstation, loading, refreshing, error)
        }
    ) { rawList, statusFilter, typeFilter, query, engine ->
        val (isWorkstation, loading, refreshing, error) = engine

        if (error != null) {
            return@combine KitchenOrderUiState(isLoading = false, isRefreshing = false, errorMessage = error.message ?: "Unknown error")
        }

        if (loading && rawList.isEmpty() && collectionJob?.isActive != true) {
            return@combine KitchenOrderUiState(isLoading = true, isRefreshing = refreshing)
        }

        var baseOrders: List<KitchenOrderDetailData>
        val computedFilters = mutableListOf<TableFilterData>()

        if (isWorkstation) {
            val rejectedOrders = rawList.filter {
                val s = it.status.uppercase()
                val os = it.orderStatus.uppercase()
                s == "REJECTED" || s == "CANCELLED" || os == "REJECTED" || os == "CANCELLED"
            }
            // --- WORKSTATION CONTEXT (Preparing/Ready/Completed/Served/Paid/Rejected) ---
            val workstationBase = rawList.filter {
                val s = it.status.uppercase()
                val os = it.orderStatus.uppercase()
                s != "NEW" && s != "PENDING" && s != "REJECTED" && s != "CANCELLED" && os != "REJECTED" && os != "CANCELLED"
            }.sortedWith(
                compareByDescending<KitchenOrderDetailData> { order ->
                    val isUnfinished = !order.status.equals("COMPLETED", ignoreCase = true) &&
                            !order.status.equals("SERVED", ignoreCase = true) &&
                            !order.status.equals("PAID", ignoreCase = true)
                    val ts = order.timestamp?.toDate()?.time ?: System.currentTimeMillis()
                    val min = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - ts)
                    if (isUnfinished && min >= 15) 1 else 0
                }.thenByDescending {
                    it.timestamp?.seconds ?: 0L
                }
            )
            
            val countAll = workstationBase.size
            val countPreparing = workstationBase.count { it.status.equals("Preparing", ignoreCase = true) }
            val countReady = workstationBase.count { it.status.equals("Ready", ignoreCase = true) }
            val countCompleted = workstationBase.count {
                val s = it.status.uppercase()
                s == "COMPLETED" || s == "SERVED" || s == "PAID"
            }
            val countRejected = rejectedOrders.size

            computedFilters.add(TableFilterData("1", "All ($countAll)", statusFilter == "All"))
            computedFilters.add(TableFilterData("2", "Preparing ($countPreparing)", statusFilter == "Preparing"))
            computedFilters.add(TableFilterData("3", "Ready ($countReady)", statusFilter == "Ready"))
            computedFilters.add(TableFilterData("4", "Completed ($countCompleted)", statusFilter == "Completed"))
            computedFilters.add(TableFilterData("5", "Rejected ($countRejected)", statusFilter == "Rejected"))

            // Apply active status filter
            baseOrders = if (statusFilter == "Completed") {
                workstationBase.filter {
                    val s = it.status.uppercase()
                    s == "COMPLETED" || s == "SERVED" || s == "PAID"
                }
            } else if (statusFilter == "Rejected") {
                rejectedOrders
            } else if (statusFilter != "All") {
                workstationBase.filter { it.status.equals(statusFilter, ignoreCase = true) }
            } else {
                workstationBase
            }
        } else {
            val logBase = rawList.filter {
                val s = it.status.uppercase()
                s == "NEW" || s == "PENDING"
            }.sortedWith(
                compareByDescending<KitchenOrderDetailData> { order ->
                    val ts = order.timestamp?.toDate()?.time ?: System.currentTimeMillis()
                    val min = java.util.concurrent.TimeUnit.MILLISECONDS.toMinutes(System.currentTimeMillis() - ts)
                    if (min >= 15) 1 else 0
                }.thenByDescending {
                    it.timestamp?.seconds ?: 0L
                }
            )
            
            val countAll = logBase.size
            val countTakeaway = logBase.count { 
                val norm = it.orderType.lowercase().trim().replace("-", "").replace("_", "").replace(" ", "")
                norm.contains("take") || norm.contains("delivery") || norm.contains("quick")
            }
            val countDineIn = logBase.count { 
                val norm = it.orderType.lowercase().trim().replace("-", "").replace("_", "").replace(" ", "")
                norm == "dinein" || norm == "normal" || norm.isEmpty() || norm.contains("dine")
            }

            computedFilters.add(TableFilterData("1", "All ($countAll)", typeFilter == "All"))
            computedFilters.add(TableFilterData("2", "Takeaway ($countTakeaway)", typeFilter == "Takeaway"))
            computedFilters.add(TableFilterData("3", "Dine In ($countDineIn)", typeFilter == "Dine In"))

            // Apply active type filter
            baseOrders = if (typeFilter != "All") {
                logBase.filter {
                    val normalizedType = it.orderType.lowercase().trim().replace("-", "").replace("_", "").replace(" ", "")
                    val normalizedFilter = typeFilter.lowercase().trim().replace("-", "").replace("_", "").replace(" ", "")
                    
                    when (normalizedFilter) {
                        "dinein" -> normalizedType == "dinein" || normalizedType == "normal" || normalizedType.isEmpty() || normalizedType.contains("dine")
                        "takeaway" -> normalizedType == "takeaway" || normalizedType == "delivery" || normalizedType == "quicksale" || normalizedType.contains("take")
                        else -> normalizedType == normalizedFilter
                    }
                }
            } else {
                logBase
            }
        }

        // 2. Apply Search Query (Matches Order ID or Table Name)
        if (query.isNotEmpty()) {
            baseOrders = baseOrders.filter {
                it.orderId.contains(query, ignoreCase = true) ||
                        it.tableName.contains(query, ignoreCase = true)
            }
        }

        KitchenOrderUiState(
            isLoading = false,
            isRefreshing = refreshing,
            orders = baseOrders,
            filters = computedFilters,
            errorMessage = null
        )
    }.flowOn(Dispatchers.Default)
     .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KitchenOrderUiState(isLoading = true))

    /**
     * Re-triggers the real-time Firestore stream (e.g. for SwipeRefresh / Retry button)
     */
    fun forceRefresh(managerId: String) {
        if (managerId.isEmpty()) return
        Log.d(TAG, "forceRefresh: Re-triggering real-time stream for manager: $managerId")
        _isRefreshing.value = true
        collectionJob?.cancel()
        collectionJob = null
        _error.value = null
        startListeningOrders(managerId)
    }

    /**
     * Initializes the real-time Firestore stream for the restaurant.
     */
    fun startListeningOrders(managerId: String) {
        if (managerId.isEmpty()) {
            Log.e(TAG, "startListeningOrders: Manager ID is empty. Stream cannot be started.")
            return
        }

        if (collectionJob?.isActive == true) {
            Log.d(TAG, "Kitchen stream already active. Skipping restart.")
            return
        }

        Log.i(TAG, "startListeningOrders: Opening real-time stream for manager: $managerId")
        _error.value = null
        collectionJob = viewModelScope.launch {
            repository.getRealtimeKitchenOrderDetailDatas(managerId)
                .catch { exception ->
                    Log.e(TAG, "Firestore Stream: Error encountered", exception)
                    _isLoading.value = false
                    _isRefreshing.value = false
                    _error.value = exception
                }
                .collect { incomingList ->
                    Log.d(TAG, "Firestore Stream: Received update with ${incomingList.size} documents.")
                    _isLoading.value = false
                    _isRefreshing.value = false
                    _error.value = null
                    _rawOrders.value = incomingList
                }
        }
    }

    fun setStatusFilter(status: String) {
        Log.d(TAG, "Filter Change: Status -> '$status'")
        _selectedStatusFilter.value = status
    }

    fun setWorkstationContext(isWorkstation: Boolean) {
        Log.d(TAG, "Context Change: Workstation Mode -> $isWorkstation")
        _isWorkstationContext.value = isWorkstation
    }

    fun setTypeFilter(type: String) {
        Log.d(TAG, "Filter Change: Type -> '$type'")
        _selectedTypeFilter.value = type
    }

    fun setSearchQuery(query: String) {
        Log.v(TAG, "Filter Change: Search Query -> '$query'")
        _searchQuery.value = query
    }
}
