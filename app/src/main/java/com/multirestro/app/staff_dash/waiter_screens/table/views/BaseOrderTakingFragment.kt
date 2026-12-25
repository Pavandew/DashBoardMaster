package com.multirestro.app.staff_dash.waiter_screens.table.views

import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.OnBackPressedCallback
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentOrderTakingBinding
import com.multirestro.app.utils.SessionManager
import com.multirestro.app.master_dash.utils.SearchQueryManager
import com.multirestro.app.staff_dash.waiter_screens.table.adapter.*
import com.multirestro.app.staff_dash.waiter_screens.table.models.*
import com.multirestro.app.staff_dash.waiter_screens.table.repo.OrderTakingRepository
import com.multirestro.app.staff_dash.waiter_screens.table.viewModels.*
import com.multirestro.app.staff_dash.waiter_screens.table.utils.ItemCustomizationOverlayManager
import kotlinx.coroutines.launch

/**
 * Base fragment for the Order Taking UI.
 * Coordinates between Session (shared activity-scoped) and Menu UI (fragment-scoped) ViewModels.
 * Handles the display of categories, diet filters, food items, and the search engine.
 */
abstract class BaseOrderTakingFragment : Fragment() {

    companion object {
        private const val TAG = "BaseOrderTakingFrag"
    }

    protected var _binding: FragmentOrderTakingBinding? = null
    protected val binding get() = _binding!!

    protected val sessionManager by lazy { SessionManager(requireContext()) }
    
    // ACTIVITY-SCOPED: Persistent Session & Cart logic
    protected val sessionViewModel: OrderTakingViewModel by activityViewModels {
        OrderTakingViewModel.OrderViewModelFactory(OrderTakingRepository())
    }

    // FRAGMENT-SCOPED: Volatile Menu UI logic
    private val menuViewModel: OrderMenuViewModel by viewModels {
        OrderTakingViewModel.OrderViewModelFactory(OrderTakingRepository())
    }

    private val customizationViewModel: ItemCustomizationViewModel by viewModels()
    private var overlayManager: ItemCustomizationOverlayManager? = null

    private lateinit var foodAdapter: FoodMenuAdapter
    private var searchManager: SearchQueryManager<FoodItemData>? = null
    private var isProgrammaticScroll = false
    private var isVegSwitchToggling = false

    /**
     * Navigation hook for subclasses (Waiter/Cashier) to handle cart opening.
     */
    abstract fun onCartClicked()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentOrderTakingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "onViewCreated: Initializing Ordering UI components.")

        setupBackPressHandling()
        setupCommonUI()
        setupRecyclerLayouts()
        setupSearchEngine()
        setupCustomizationOverlay()
        
        val managerId = sessionManager.getRestaurantId()
        setupRetryButton(managerId)
        observeViewStates()
        
        // 1. Initialize session meta-data in the Activity-scoped ViewModel
        val tableId = arguments?.getString("tableId") ?: ""
        val floorId = arguments?.getString("floorId") ?: ""
        val tableName = arguments?.getString("tableName") ?: "Order"
        val status = arguments?.getString("status") ?: "FREE"
        val existingDocId = arguments?.getString("existingOrderDocId")
        val existingOrderId = arguments?.getString("existingOrderId")
        
        sessionViewModel.startOrderSession(tableId, floorId, tableName, status, existingDocId, existingOrderId)

        // 2. Fetch or Resume active order if the table is already occupied
        if (managerId.isNotEmpty()) {
            val floorId = arguments?.getString("floorId") ?: ""
            if (!existingDocId.isNullOrEmpty()) {
                sessionViewModel.resumeOrderSession(managerId, floorId, tableId, existingDocId)
            } else if (status.uppercase() != "FREE") {
                sessionViewModel.findAndResumeOrderSession(managerId, floorId, tableId)
            }
            
            // FIX: Ensure the persistent catalog starts loading/syncing in the Activity-scoped ViewModel
            sessionViewModel.loadCatalog(managerId)
        }
        
        // 3. Load Menu Data (Fragment Local)
        Log.d(TAG, "UI: Initializing Menu Catalog from active session.")
        menuViewModel.loadMenuData(
            currentCart = sessionViewModel.originalFoodList.value,
            initialCategories = sessionViewModel.categories.value
        )
    }

    private fun setupCommonUI() {
        binding.btnViewCart.setOnClickListener { onCartClicked() }
        binding.btnOrderTakingBack.setOnClickListener { 
            if (overlayManager?.isVisible() == true) overlayManager?.hide() else parentFragmentManager.popBackStack()
        }
        val rawTableName = arguments?.getString("tableName") ?: "N/A"
        val formattedTableName = when {
            rawTableName.isBlank() || rawTableName.equals("N/A", ignoreCase = true) -> "Table"
            rawTableName.startsWith("Table -", ignoreCase = true) -> rawTableName
            rawTableName.startsWith("Table", ignoreCase = true) -> {
                val num = rawTableName.substringAfter("Table").trim().removePrefix("-").trim()
                if (num.isNotEmpty()) "Table - $num" else rawTableName
            }
            rawTableName.startsWith("Counter", ignoreCase = true) || rawTableName.startsWith("Takeaway", ignoreCase = true) -> {
                rawTableName
            }
            else -> {
                val num = rawTableName.trim()
                "Table - $num"
            }
        }
        binding.tvOrderTakingTitle.text = formattedTableName
        binding.searchBar.etSearchOrder.hint = "Search in menu..."

        // Adjust View Cart button margin dynamically to sit safely above system navigation bar
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.btnViewCart) { view, insets ->
            val navInsets = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            val baseMargin = (16 * resources.displayMetrics.density).toInt()
            val params = view.layoutParams as? ViewGroup.MarginLayoutParams
            if (params != null) {
                val extraInset = if (navInsets.bottom > 0) Math.min(navInsets.bottom, (16 * resources.displayMetrics.density).toInt()) else 0
                params.bottomMargin = baseMargin + extraInset
                view.layoutParams = params
            }
            insets
        }
    }

    private fun setupRecyclerLayouts() {
        // Setup Domino's Category TabLayout Listener
        binding.tabLayoutCategories.addOnTabSelectedListener(object : com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: com.google.android.material.tabs.TabLayout.Tab?) {
                val catId = tab?.tag as? String ?: return
                if (!isProgrammaticScroll) {
                    isProgrammaticScroll = true
                    menuViewModel.selectCategory(catId, sessionViewModel.originalFoodList.value)
                    scrollToCategory(catId)
                }
            }
            override fun onTabUnselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
            override fun onTabReselected(tab: com.google.android.material.tabs.TabLayout.Tab?) {}
        })
        
        // Setup Veg-Only Switch with instant visual ON/OFF state differentiation
        binding.switchVegOnly.setOnCheckedChangeListener { _, isChecked ->
            val filterId = if (isChecked) "VEG" else "ALL_DIET"
            Log.d(TAG, "Filter: Veg Only Switch toggled: $isChecked (Filter: $filterId)")

            isVegSwitchToggling = true

            if (isChecked) {
                val activeBg = ContextCompat.getColor(requireContext(), R.color.veg_switch_active_bg)
                val activeStroke = ContextCompat.getColor(requireContext(), R.color.veg_switch_active_stroke)
                val white = ContextCompat.getColor(requireContext(), R.color.white)
                val activeTrack = ContextCompat.getColor(requireContext(), R.color.veg_switch_active_track)

                binding.cardVegSwitch.setCardBackgroundColor(activeBg)
                binding.cardVegSwitch.strokeColor = activeStroke
                binding.tvVegLabel.setTextColor(white)
                binding.switchVegOnly.thumbTintList = ColorStateList.valueOf(white)
                binding.switchVegOnly.trackTintList = ColorStateList.valueOf(activeTrack)
            } else {
                val inactiveBg = ContextCompat.getColor(requireContext(), R.color.veg_switch_inactive_bg)
                val inactiveStroke = ContextCompat.getColor(requireContext(), R.color.veg_switch_inactive_stroke)
                val inactiveText = ContextCompat.getColor(requireContext(), R.color.veg_switch_inactive_text)
                val inactiveThumb = ContextCompat.getColor(requireContext(), R.color.veg_switch_inactive_thumb)

                binding.cardVegSwitch.setCardBackgroundColor(inactiveBg)
                binding.cardVegSwitch.strokeColor = inactiveStroke
                binding.tvVegLabel.setTextColor(inactiveText)
                binding.switchVegOnly.thumbTintList = ColorStateList.valueOf(inactiveThumb)
                binding.switchVegOnly.trackTintList = ColorStateList.valueOf(inactiveStroke)
            }

            menuViewModel.selectDietFilter(filterId, sessionViewModel.originalFoodList.value)
        }

        // Setup Main Food Menu List
        foodAdapter = FoodMenuAdapter(
            onQuantityIncreased = { item ->
                sessionViewModel.updateItemQuantity(item.id, true)
            },
            onQuantityDecreased = { item ->
                sessionViewModel.updateItemQuantity(item.id, false)
            },
            onItemClick = { item ->
                showCustomizationOverlay(item)
            }
        )
        binding.rvMenuItems.adapter = foodAdapter

        setupScrollSync()
    }

    private fun setupCustomizationOverlay() {
        overlayManager = ItemCustomizationOverlayManager(requireContext()) { foodId, quantity, variant, addons, variantPrice ->
            sessionViewModel.setItemCustomization(foodId, quantity, variant, addons, variantPrice)
        }

        // Connect the overlay to the customization ViewModel to handle dynamic addon loading
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                customizationViewModel.addonsState.collect { addonsMap ->
                    val openId = overlayManager?.getCurrentItemId()
                    if (overlayManager?.isVisible() == true && openId != null) {
                        val updatedItem = sessionViewModel.originalFoodList.value.find { it.id == openId }
                        updatedItem?.let {
                            it.availableAddons = addonsMap[openId] ?: emptyList()
                            overlayManager?.refreshList(it)
                        }
                    }
                }
            }
        }
    }

    private fun showCustomizationOverlay(item: FoodItemData) {
        val managerId = sessionManager.getRestaurantId()
        val catalogId = item.catalogItemId.ifEmpty { item.id }
        if (managerId.isNotEmpty() && item.categoryId.isNotEmpty()) {
            customizationViewModel.loadAddons(managerId, item.categoryId, catalogId)
        }
        item.availableAddons = customizationViewModel.getAddonsForItem(catalogId)
        overlayManager?.show(item)
    }

    private var lastObservedCatId: String? = null

    /**
     * Logic to highlight the top category chip based on current list scroll position.
     */
    private fun setupScrollSync() {
        binding.rvMenuItems.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (isProgrammaticScroll) return
                val layoutManager = recyclerView.layoutManager as? LinearLayoutManager ?: return
                val firstPos = layoutManager.findFirstVisibleItemPosition()
                if (firstPos != RecyclerView.NO_POSITION) {
                    val isAtTop = firstPos == 0 && (layoutManager.findViewByPosition(0)?.top ?: 0) >= 0
                    val catId = if (isAtTop) "ALL_ITEMS" else {
                        when (val item = foodAdapter.currentList.getOrNull(firstPos)) {
                            is MenuItemType.Header -> item.id
                            is MenuItemType.Food -> item.food.categoryId
                            else -> "ALL_ITEMS"
                        }
                    }
                    
                    // FIX: Only trigger VM update if the category actually changed to avoid redundant UI cycles
                    if (catId != lastObservedCatId) {
                        menuViewModel.syncCategoryHighlight(catId)
                        lastObservedCatId = catId

                        // Sync active tab in Domino's TabLayout
                        for (i in 0 until binding.tabLayoutCategories.tabCount) {
                            val tab = binding.tabLayoutCategories.getTabAt(i)
                            if (tab?.tag == catId && !tab.isSelected) {
                                tab.select()
                                break
                            }
                        }
                    }
                }
            }
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_IDLE) isProgrammaticScroll = false
            }
        })
    }

    private fun setupRetryButton(managerId: String) {
        binding.includeErrorState.btnErrorRetry.setOnClickListener {
            Log.d(TAG, "Retry button clicked on Menu Taking")
            binding.includeErrorState.layoutErrorContainer.visibility = View.GONE
            reloadMenu(managerId)
        }
    }

    private fun reloadMenu(managerId: String) {
        if (managerId.isNotEmpty()) {
            sessionViewModel.loadCatalog(managerId, forceRefresh = true)
            menuViewModel.loadMenuData(
                currentCart = sessionViewModel.originalFoodList.value,
                initialCategories = sessionViewModel.categories.value
            )
        }
    }

    private fun observeViewStates() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                
                // Observe Menu UI Logic (List rendering and Filtering)
                launch {
                    menuViewModel.uiState.collect { state ->
                        binding.pbLoading.visibility = if (state.isLoading) View.VISIBLE else View.GONE

                        if (state.errorMessage != null) {
                            binding.pbLoading.visibility = View.GONE
                            binding.rvMenuItems.visibility = View.GONE
                            binding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                            binding.includeErrorState.layoutErrorContainer.visibility = View.VISIBLE
                            binding.includeErrorState.tvErrorStateMessage.text = state.errorMessage
                        } else {
                            binding.includeErrorState.layoutErrorContainer.visibility = View.GONE

                            val isSearchActive = !binding.searchBar.etSearchOrder.text.isNullOrEmpty()
                            val isVegActive = binding.switchVegOnly.isChecked
                            val listIsEmpty = if (isSearchActive) foodAdapter.currentList.isEmpty() else state.displayItems.isEmpty()

                            if (listIsEmpty && !state.isLoading) {
                                binding.rvMenuItems.visibility = View.GONE
                                binding.includeEmptyState.layoutEmptyContainer.visibility = View.VISIBLE
                                binding.includeEmptyState.ivEmptyStateIcon.setImageResource(R.drawable.ic_restaurant_24dp)
                                if (isSearchActive || isVegActive) {
                                    binding.includeEmptyState.tvEmptyStateTitle.text = "No Matching Food Items"
                                    binding.includeEmptyState.tvEmptyStateMessage.text = "No food items match your search query or veg filter. Try clearing search or filters."
                                } else {
                                    binding.includeEmptyState.tvEmptyStateTitle.text = "No Menu Items Added"
                                    binding.includeEmptyState.tvEmptyStateMessage.text = "No food menu items have been added to this restaurant yet. Contact your manager to add dishes."
                                }
                            } else {
                                binding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                                binding.rvMenuItems.visibility = View.VISIBLE
                            }
                        }
                        
                        // Populate Category Tabs
                        val currentTabs = (0 until binding.tabLayoutCategories.tabCount).map { i ->
                            binding.tabLayoutCategories.getTabAt(i)?.tag as? String
                        }
                        val newCatIds = state.categories.map { it.id }

                        if (currentTabs != newCatIds) {
                            binding.tabLayoutCategories.removeAllTabs()
                            state.categories.forEach { cat ->
                                val tab = binding.tabLayoutCategories.newTab()
                                    .setText(cat.name)
                                    .setTag(cat.id)
                                binding.tabLayoutCategories.addTab(tab, cat.isSelected)
                            }
                        } else if (!isVegSwitchToggling) {
                            val selectedCat = state.categories.find { it.isSelected }
                            if (selectedCat != null) {
                                for (i in 0 until binding.tabLayoutCategories.tabCount) {
                                    val tab = binding.tabLayoutCategories.getTabAt(i)
                                    if (tab?.tag == selectedCat.id && !tab.isSelected) {
                                        tab.select()
                                        break
                                    }
                                }
                            }
                        }
                        isVegSwitchToggling = false

                        // Update the RecyclerView: Only submit grouped list if search is not active
                        // FIX: Keep search manager's data list in sync with the latest quantities
                        if (state.menuItems.isNotEmpty()) {
                            searchManager?.updateDataList(state.menuItems)
                        }

                        if (binding.searchBar.etSearchOrder.text.isNullOrEmpty()) {
                            foodAdapter.submitList(state.displayItems)
                        }
                    }
                }
                
                // Observe Session/Cart Logic (Price totals and Stepper numbers)
                launch {
                    sessionViewModel.cartSummary.collect { summary ->
                        binding.tvCartCountLabel.text = "View Cart (${summary.totalItems})"
                        binding.tvCartTotalPrice.text = "₹ ${summary.totalPrice}"
                        binding.btnViewCart.visibility = if (summary.totalItems > 0) View.VISIBLE else View.GONE
                    }
                }

                // Observe persistent categories from Session VM and sync them to the Menu UI
                launch {
                    sessionViewModel.categories.collect { categories ->
                        if (categories.isNotEmpty()) {
                            Log.d(TAG, "UI: Syncing ${categories.size} categories from Session to Menu.")
                            menuViewModel.syncCategories(categories)
                        }
                    }
                }

                // Observe food items catalog from Session VM and sync to Menu UI and Search Manager
                launch {
                    sessionViewModel.originalFoodList.collect { foodList ->
                        if (foodList.isNotEmpty()) {
                            menuViewModel.updateFoodCatalog(foodList)
                            searchManager?.updateDataList(foodList)
                        }
                    }
                }
            }
        }
    }

    private fun scrollToCategory(categoryId: String) {
        val position = if (categoryId == "ALL_ITEMS") 0 else foodAdapter.currentList.indexOfFirst { (it is MenuItemType.Header && it.id == categoryId) }
        if (position != -1) (binding.rvMenuItems.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(position, 0)
    }

    private fun setupSearchEngine() {
        searchManager = SearchQueryManager(
            binding.searchBar.etSearchOrder, 
            menuViewModel.getRawFoodList(),
            { filtered ->
                if (binding.searchBar.etSearchOrder.text.isNullOrEmpty()) {
                    foodAdapter.submitList(menuViewModel.uiState.value.displayItems)
                } else {
                    foodAdapter.submitList(filtered.map { MenuItemType.Food(it) })
                }
            }, 
            { item, query -> item.name.contains(query, ignoreCase = true) }
        )
    }

    private fun setupBackPressHandling() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (overlayManager?.isVisible() == true) overlayManager?.hide() else { isEnabled = false; requireActivity().onBackPressedDispatcher.onBackPressed() }
            }
        })
    }

    override fun onDestroyView() { 
        super.onDestroyView()
        Log.d(TAG, "onDestroyView: Cleaning up Fragment View Binding.")
        _binding = null 
    }
}
