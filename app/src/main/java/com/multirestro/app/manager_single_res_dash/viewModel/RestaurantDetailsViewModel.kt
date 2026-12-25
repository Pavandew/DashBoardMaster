package com.multirestro.app.manager_single_res_dash.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.manager_single_res_dash.repo.RestaurantDetailsRepository
import com.multirestro.app.manager_single_res_dash.uistate.RestaurantDetailsUiState
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class RestaurantDetailsViewModel : ViewModel() {

    private val repository = RestaurantDetailsRepository()

    private val _uiState = MutableStateFlow<RestaurantDetailsUiState>(RestaurantDetailsUiState.Loading)
    val uiState: StateFlow<RestaurantDetailsUiState> = _uiState.asStateFlow()

    /**
     * Fetches restaurant details using the repository and updates the UI state.
     * Implements "Fast-Open" by checking local cache first with a 5-minute TTL to save Firestore reads.
     */
    fun fetchRestaurantDetails(
        restaurantId: String,
        sessionManager: SessionManager,
        forceRefresh: Boolean = false
    ) {
        val cachedData = sessionManager.getCachedRestaurantDetails()
        val isCacheFresh = sessionManager.isRestaurantDetailsCacheValid(5 * 60 * 1000L)

        if (cachedData != null) {
            Log.d("ResDetailsVM", "Fast-Open: Emitting cached restaurant details")
            _uiState.value = RestaurantDetailsUiState.Success(cachedData)
        } else {
            _uiState.value = RestaurantDetailsUiState.Loading
        }

        // Skip redundant background Firestore reads if cache is fresh (< 5 mins old) and not force refreshed
        if (isCacheFresh && !forceRefresh) {
            Log.d("ResDetailsVM", "Cache is fresh (< 5 mins). Skipping redundant Firestore read!")
            return
        }

        // BACKGROUND REFRESH: Fetch from Firestore only if cache is missing/stale or forceRefresh is true
        viewModelScope.launch {
            Log.d("ResDetailsVM", "Background Refresh: Fetching latest details for ID: $restaurantId")
            
            val result = repository.getRestaurantDetails(restaurantId)
            
            result.onSuccess { details ->
                if (details != null) {
                    sessionManager.saveRestaurantDetails(details)
                    _uiState.value = RestaurantDetailsUiState.Success(details)
                } else if (_uiState.value !is RestaurantDetailsUiState.Success) {
                    _uiState.value = RestaurantDetailsUiState.Error("No data found")
                }
            }.onFailure { e ->
                if (_uiState.value !is RestaurantDetailsUiState.Success) {
                    _uiState.value = RestaurantDetailsUiState.Error(e.message ?: "Failed to fetch data")
                }
                Log.e("ResDetailsVM", "Background fetch failed", e)
            }
        }
    }
}
