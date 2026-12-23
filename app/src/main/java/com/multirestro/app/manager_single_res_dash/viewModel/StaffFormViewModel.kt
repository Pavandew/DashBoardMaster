package com.multirestro.app.manager_single_res_dash.viewModel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.manager_single_res_dash.uistate.FirebaseUiState
import com.multirestro.app.manager_single_res_dash.models.StaffDataModel
import com.multirestro.app.manager_single_res_dash.repo.StaffFormRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface PhoneCheckState {
    object Idle : PhoneCheckState
    object Checking : PhoneCheckState
    object Available : PhoneCheckState
    object AlreadyRegistered : PhoneCheckState
    data class Error(val errorMsg: String) : PhoneCheckState
}

class StaffFormViewModel(
    private val repo: StaffFormRepository = StaffFormRepository()
): ViewModel() {

    companion object {
        private const val TAG = "StaffFormViewModel"
    }

    private val _currentStaffData = MutableStateFlow(StaffDataModel())
    val currentStaffData: StateFlow<StaffDataModel> = _currentStaffData

    private val _uiState = MutableStateFlow<FirebaseUiState>(FirebaseUiState.Idle)
    val uiState: StateFlow<FirebaseUiState> = _uiState

    private val _phoneState = MutableStateFlow<PhoneCheckState>(PhoneCheckState.Idle)
    val phoneState: StateFlow<PhoneCheckState> = _phoneState.asStateFlow()

    private val _isEditMode = MutableStateFlow(false)
    val isEditMode: StateFlow<Boolean> = _isEditMode.asStateFlow()

    fun setEditMode(isEdit: Boolean, staffData: StaffDataModel? = null) {
        _isEditMode.value = isEdit
        if (isEdit && staffData != null) {
            _currentStaffData.value = staffData
            Log.d(TAG, "Edit Mode Active: [ID=${staffData.id}, Name=${staffData.staffName}]")
        } else {
            clearFormData()
        }
    }

    fun updateStaffData(data: StaffDataModel) {
        _currentStaffData.value = data
    }

    fun updateDocumentUris(photoUri: String? = null, documentUri: String? = null) {
        var current = _currentStaffData.value
        if (photoUri != null) current = current.copy(profilePhotoUrl = photoUri)
        if (documentUri != null) current = current.copy(documentImageUrl = documentUri)
        _currentStaffData.value = current
    }

    // ✅ UPDATED: Removed auto-generated credentials from Step 1
    fun updateStep1Data(
        staffName: String, mobile: String, email: String, gender: String,
        role: String, department: String, joiningData: String, shift: String, salary: String,
        profilePhotoUrl: String = ""
    ) {
        Log.d(TAG, "➡ STEP 1 CACHED: [Name=$staffName, Mobile=$mobile, Role=$role]")

        val currentPhoto = profilePhotoUrl.ifEmpty { _currentStaffData.value.profilePhotoUrl }

        _currentStaffData.value = _currentStaffData.value.copy(
            staffName = staffName, mobile = mobile, email = email, gender = gender,
            role = role, department = department, joiningDate = joiningData, shift = shift, salary = salary,
            profilePhotoUrl = currentPhoto
        )
    }

    fun submitFinalStaffData(
        context: android.content.Context, ownerUid: String, documentType: String, documentNumber: String, permission: List<String>
    ) {
        if (_isEditMode.value) {
            handleUpdateStaff(context, ownerUid, documentType, documentNumber, permission)
        } else {
            handleNewStaffRegistration(context, ownerUid, documentType, documentNumber, permission)
        }
    }

    private fun handleNewStaffRegistration(
        context: android.content.Context, ownerUid: String, documentType: String, documentNumber: String, permission: List<String>
    ) {
        // ✅ GENERATE CREDENTIALS AT THE LAST MOMENT
        val name = _currentStaffData.value.staffName
        val mobile = _currentStaffData.value.mobile

        val cleanedName = name.replace("\\s".toRegex(), "").uppercase()
        val mobileSuffix = if (mobile.length >= 4) mobile.substring(mobile.length - 4) else mobile
        val generatedStaffId = "${cleanedName}${mobileSuffix}"
        val generatedPassword = generateRandomPin()

        val currentTimestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        // Appends step 2 validation criteria and newly generated credentials
        val finalData = _currentStaffData.value.copy(
            staffId = generatedStaffId,
            password = generatedPassword,
            documentType = documentType,
            documentNumber = documentNumber,
            permissions = permission,
            updatedAt = currentTimestamp
        )

        Log.d(TAG, "FINAL SUBMISSION PAYLOAD: ID=$generatedStaffId, RegisteredAt=$currentTimestamp")

        viewModelScope.launch {
            _uiState.value = FirebaseUiState.Loading

            val result = repo.saveStaffToFirestore(context, finalData, ownerUid)
            processResult(result, finalData)
        }
    }

    private fun handleUpdateStaff(
        context: android.content.Context, ownerUid: String, documentType: String, documentNumber: String, permission: List<String>
    ) {
        val lastUpdatedTimestamp = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date())

        val finalData = _currentStaffData.value.copy(
            documentType = documentType,
            documentNumber = documentNumber,
            permissions = permission,
            updatedAt = lastUpdatedTimestamp
        )

        Log.d(TAG, "FINAL UPDATE PAYLOAD: ID=${finalData.id}, Name=${finalData.staffName}, UpdatedAt=$lastUpdatedTimestamp")

        viewModelScope.launch {
            _uiState.value = FirebaseUiState.Loading

            val result = repo.updateStaffInFirestore(context, finalData, ownerUid)
            processResult(result, finalData)
        }
    }

    private fun processResult(result: Result<Unit>, finalData: StaffDataModel) {
        result.fold(
            onSuccess = {
                Log.d(TAG, "Firebase Transaction Success!")
                _currentStaffData.value = finalData
                _uiState.value = FirebaseUiState.Success
            },
            onFailure = {
                Log.e(TAG, " Firebase Transaction Failed: ${it.message}", it)
                _uiState.value = FirebaseUiState.Error(it.message ?: "Transaction failed")
            }
        )
    }

    private fun generateRandomPin(): String {
        val numbersList = "1234567890"
        return (1..6).map { numbersList.random() }.joinToString("")
    }

    fun verifyMobileAndProceed(ownerUid: String, mobile: String, onSuccessToProceed: () -> Unit) {
        // If in edit mode and mobile hasn't changed, skip verification
        if (_isEditMode.value && mobile == _currentStaffData.value.mobile) {
            Log.d(TAG, "Edit mode: Mobile unchanged ($mobile). Skipping verification.")
            onSuccessToProceed()
            return
        }

        viewModelScope.launch {
            _phoneState.value = PhoneCheckState.Checking
            repo.isMobileNumberRegistered(ownerUid, mobile).fold(
                onSuccess = { isRegistered ->
                    if (isRegistered) {
                        Log.d(TAG, "Phone number is already registered: $mobile")
                        _phoneState.value = PhoneCheckState.AlreadyRegistered
                    } else {
                        _phoneState.value = PhoneCheckState.Available
                        onSuccessToProceed() // Triggers the navigation blocks setup instantly
                    }
                },
                onFailure = {
                    _phoneState.value = PhoneCheckState.Error(it.message ?: "Verification failed")
                }
            )
        }
    }

    fun resetPhoneState() { _phoneState.value = PhoneCheckState.Idle }
    fun resetState() { _uiState.value = FirebaseUiState.Idle }
    fun clearFormData() {
        _currentStaffData.value = StaffDataModel()
        _phoneState.value = PhoneCheckState.Idle
        _uiState.value = FirebaseUiState.Idle
        _isEditMode.value = false
        Log.d(TAG, "Staff form data cleared")
    }
}
