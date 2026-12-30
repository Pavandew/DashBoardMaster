package com.multirestro.app.notifications.alert

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.multirestro.app.R
import com.multirestro.app.databinding.FragmentWaiterNotificationBinding
import com.multirestro.app.staff_dash.waiter_screens.WaiterHomeActivity
import com.multirestro.app.staff_dash.billing_screens.CashierHomeActivity
import com.multirestro.app.staff_dash.kitchen_screens.KitchenHomeActivity
import com.multirestro.app.utils.AppRoleConstants
import com.multirestro.app.popup_manager.DeleteDialogHelper
import com.multirestro.app.utils.SessionManager
import kotlinx.coroutines.launch

/**
 * Fragment responsible for displaying the role-filtered Notification Feed.
 */
class NotificationFragment : Fragment() {

    companion object {
        private const val TAG = "NotificationFragment"
    }

    private var _binding: FragmentWaiterNotificationBinding? = null
    private val binding get() = _binding!!

    private val sessionManager by lazy { SessionManager(requireContext()) }
    private val viewModel: NotificationViewModel by viewModels {
        NotificationViewModel.NotificationViewModelFactory(sessionManager)
    }

    private lateinit var notificationAdapter: NotificationAdapter
    private var hasUnreadNotifications: Boolean = false
    private var isInSelectionMode: Boolean = false

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            Log.i(TAG, "Notification permission granted.")
            viewModel.observeNotificationStream()
        } else {
            Log.w(TAG, "Notification permission denied.")
            Toast.makeText(context, "Please enable notifications to receive alerts", Toast.LENGTH_LONG).show()
            viewModel.observeNotificationStream()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentWaiterNotificationBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Log.i(TAG, "Notification screen initialized.")

        setupToolbar()
        setupRecyclerView()
        setupBackPressHandler()
        applyThemeBasedOnRole()
        observeViewModel()

        checkNotificationPermission()
    }

    private fun setupBackPressHandler() {
        requireActivity().onBackPressedDispatcher.addCallback(
            viewLifecycleOwner,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (::notificationAdapter.isInitialized && notificationAdapter.isSelectionMode) {
                        Log.d(TAG, "Back pressed during selection mode: exiting selection mode")
                        notificationAdapter.exitSelectionMode()
                    } else {
                        isEnabled = false
                        requireActivity().onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        )
    }

    private fun applyThemeBasedOnRole() {
        val role = sessionManager.getRole()
        val isManager = AppRoleConstants.isManagerRole(role)

        notificationAdapter.setConfig(dark = isManager, allowActionButtons = !isManager)

        val context = requireContext()
        val toolbar = binding.notificationToolbar

        if (isManager) {
            val bgMain = ContextCompat.getColor(context, R.color.bg_main)

            binding.root.setBackgroundColor(bgMain)
            toolbar.root.setBackgroundColor(bgMain)
            toolbar.tvMarkAllReadAction.setTextColor(ContextCompat.getColor(context, R.color.accent_blue))
            binding.includeEmptyState.tvEmptyStateMessage.setTextColor(ContextCompat.getColor(context, R.color.sub_dark_text))
        } else {
            val darkText = ContextCompat.getColor(context, R.color.text_form_primary)

            toolbar.tvNotificationToolbarTitle.setTextColor(darkText)
            toolbar.btnToolbarBack.setColorFilter(darkText)
            binding.includeEmptyState.tvEmptyStateTitle.setTextColor(darkText)
            binding.includeEmptyState.tvEmptyStateMessage.setTextColor(ContextCompat.getColor(context, R.color.gray_text))
        }
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when {
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED -> {
                    Log.d(TAG, "Notification permission already granted.")
                    viewModel.observeNotificationStream()
                }
                else -> {
                    Log.d(TAG, "Requesting notification permission.")
                    requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        } else {
            viewModel.observeNotificationStream()
        }
    }

    override fun onStart() {
        super.onStart()
        (activity as? WaiterHomeActivity)?.showBottomNavigation()
        (activity as? KitchenHomeActivity)?.showBottomNavigation()
        (activity as? CashierHomeActivity)?.showBottomNavigation()
    }

    private fun setupToolbar() {
        val toolbar = binding.notificationToolbar
        isInSelectionMode = false
        toolbar.tvNotificationToolbarTitle.text = getString(R.string.title_live_alerts)
        toolbar.tvNotificationToolbarTitle.gravity = android.view.Gravity.CENTER

        val role = sessionManager.getRole()
        val isManager = AppRoleConstants.isManagerRole(role)

        if (isManager) {
            toolbar.btnToolbarBack.visibility = View.VISIBLE
            toolbar.btnToolbarBack.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbar.btnToolbarBack.setOnClickListener {
                if (parentFragmentManager.backStackEntryCount > 0) {
                    parentFragmentManager.popBackStack()
                } else {
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        } else {
            toolbar.btnToolbarBack.visibility = View.GONE
            toolbar.btnToolbarBack.setOnClickListener(null)
        }

        toolbar.llToolbarRightActions.visibility = View.GONE
        toolbar.tvMarkAllReadAction.visibility = if (hasUnreadNotifications) View.VISIBLE else View.GONE
        toolbar.tvMarkAllReadAction.setOnClickListener {
            val count = viewModel.markAllAsRead()
            if (count > 0) {
                Toast.makeText(requireContext(), "$count notification(s) marked as read", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun updateToolbarSelectionMode(selectedCount: Int, totalCount: Int) {
        val toolbar = binding.notificationToolbar
        val context = requireContext()
        val role = sessionManager.getRole()
        val isManager = AppRoleConstants.isManagerRole(role)

        if (selectedCount > 0) {
            isInSelectionMode = true
            val titleColor = ContextCompat.getColor(context, R.color.black)

            toolbar.btnToolbarBack.visibility = View.VISIBLE
            toolbar.btnToolbarBack.setImageResource(R.drawable.ic_arrow_back_24dp)
            toolbar.btnToolbarBack.setColorFilter(titleColor)
            toolbar.btnToolbarBack.setOnClickListener {
                notificationAdapter.exitSelectionMode()
            }

            toolbar.tvNotificationToolbarTitle.text = "$selectedCount Selected"
            toolbar.tvNotificationToolbarTitle.setTextColor(titleColor)
            toolbar.tvMarkAllReadAction.visibility = View.GONE

            toolbar.llToolbarRightActions.visibility = View.VISIBLE
            toolbar.tvSelectAllAction.setTextColor(ContextCompat.getColor(context, R.color.red_alert))
            if (selectedCount == totalCount) {
                toolbar.tvSelectAllAction.text = "Deselect All"
                toolbar.tvSelectAllAction.setOnClickListener {
                    notificationAdapter.deselectAll()
                }
            } else {
                toolbar.tvSelectAllAction.text = "Select All"
                toolbar.tvSelectAllAction.setOnClickListener {
                    notificationAdapter.selectAll()
                }
            }

            toolbar.btnDeleteSelectedAction.setOnClickListener {
                confirmBatchDelete()
            }
        } else {
            setupToolbar()
            applyThemeBasedOnRole()
        }
    }

    private fun confirmBatchDelete() {
        val selectedIds = notificationAdapter.getSelectedIds()
        if (selectedIds.isEmpty()) return

        val count = selectedIds.size
        DeleteDialogHelper.showDeleteDialog(
            context = requireContext(),
            title = "Delete Notifications",
            message = "Are you sure you want to permanently erase $count selected notification(s)?",
            confirmButtonText = "Delete ($count)"
        ) {
            viewModel.deleteSelectedNotifications(selectedIds)
            notificationAdapter.exitSelectionMode()
            Toast.makeText(requireContext(), "$count notification(s) deleted", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupRecyclerView() {
        notificationAdapter = NotificationAdapter(
            onCardClicked = { clickedItem ->
                Log.d(TAG, "Alert card clicked: id=${clickedItem.id} orderId=${clickedItem.orderId} orderDocPath=${clickedItem.orderDocPath}")
                viewModel.handleNotificationClicked(clickedItem)
                if (clickedItem.orderId.isNotEmpty() || clickedItem.orderDocPath.isNotEmpty() || clickedItem.tableId.isNotEmpty()) {
                    NotificationUIHelper.navigateToNotificationContext(this, sessionManager, clickedItem)
                }
            },
            onCardLongClicked = { item ->
                Log.d(TAG, "Long clicked alert: id=${item.id}")
            },
            onSelectionChanged = { selectedCount, totalCount ->
                updateToolbarSelectionMode(selectedCount, totalCount)
            },
            onAcceptClicked = { targetItem ->
                Log.d(TAG, "Accept clicked for alert: ${targetItem.id}")
                viewModel.updateRequestStatus(targetItem.id, RequestStatus.ACCEPTED)
                Toast.makeText(context, "Request Accepted", Toast.LENGTH_SHORT).show()
            },
            onDoneClicked = { targetItem ->
                Log.d(TAG, "Done clicked for alert: ${targetItem.id}")
                viewModel.updateRequestStatus(targetItem.id, RequestStatus.DONE)
                Toast.makeText(context, "Task Completed", Toast.LENGTH_SHORT).show()
            }
        )

        binding.rvAlertsFeedContainer.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = notificationAdapter
        }

        // Attach Swipe-Left-to-Delete gesture helper from NotificationUIHelper
        NotificationUIHelper.attachSwipeToDelete(
            context = requireContext(),
            recyclerView = binding.rvAlertsFeedContainer,
            adapter = notificationAdapter,
            onItemDeleted = { deletedItem ->
                viewModel.deleteNotification(deletedItem.id)
                Toast.makeText(requireContext(), "Notification deleted", Toast.LENGTH_SHORT).show()
            }
        )
    }

    private fun observeViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    val hasItems = state.notifications.isNotEmpty()
                    hasUnreadNotifications = state.notifications.any { !it.isRead }
                    if (!isInSelectionMode) {
                        binding.notificationToolbar.tvMarkAllReadAction.visibility =
                            if (hasUnreadNotifications) View.VISIBLE else View.GONE
                    }

                    if (state.isLoading && !hasItems) {
                        Log.d(TAG, "Loading notifications state started (initial load)")
                        binding.pbAlertsLoadingIndicator.visibility = View.VISIBLE
                        binding.rvAlertsFeedContainer.visibility = View.GONE
                        binding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                    } else {
                        Log.d(TAG, "Displaying notifications: count=${state.notifications.size}")
                        binding.pbAlertsLoadingIndicator.visibility = View.GONE

                        if (hasItems) {
                            binding.includeEmptyState.layoutEmptyContainer.visibility = View.GONE
                            binding.rvAlertsFeedContainer.visibility = View.VISIBLE
                            notificationAdapter.submitList(state.notifications)
                        } else {
                            binding.rvAlertsFeedContainer.visibility = View.GONE
                            binding.includeEmptyState.layoutEmptyContainer.visibility = View.VISIBLE
                            binding.includeEmptyState.tvEmptyStateTitle.text = "All Caught Up!"
                            binding.includeEmptyState.tvEmptyStateMessage.text = "You have no active alerts or notifications at this moment."
                            binding.includeEmptyState.ivEmptyStateIcon.setImageResource(R.drawable.ic_notifications_24dp)
                        }
                    }

                    state.errorMessage?.let { error ->
                        Log.e(TAG, "Notification UI error: $error")
                        Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
