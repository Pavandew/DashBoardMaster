package com.multirestro.app.login.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.multirestro.app.login.repo.AuthRepository
import com.multirestro.app.login.uistate.SignUpUiState
import com.multirestro.app.utils.AppConstants
import com.multirestro.app.utils.SignUpValidator
import com.multirestro.app.utils.ValidationResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SignUpViewModel : ViewModel() {

    private val repository = AuthRepository()
    
    companion object{
        const val TAG = "SignUpViewModel"
    }

    private val _signUpState =
        MutableStateFlow<SignUpUiState>(SignUpUiState.Idle)

    val signUpState: StateFlow<SignUpUiState> = _signUpState

    fun signUpUser(
        fullName: String,
        phone: String,
        password: String,
        confirmPassword: String,
        role: String,
        portalType: String
    ) {
        // validation
        val result = SignUpValidator.validate(
            fullName,
            phone,
            password,
            confirmPassword
        )

        when (result) {
            is ValidationResult.Error -> {
                Log.w(TAG, "signUpUser: Validation failed for field: ${result.field} - ${result.message}")
                _signUpState.value = SignUpUiState.Error(result.field, result.message)
                return
            }

            is ValidationResult.Success -> {
                Log.d(TAG, "signUpUser: Validation successful, checking if user already exists")

                viewModelScope.launch {
                    _signUpState.value = SignUpUiState.Loading

                    repository.isPhoneRegistered(phone).fold(
                        onSuccess = { registered ->
                            if (registered) {
                                Log.w(TAG, "signUpUser: Mobile is already registered")
                                _signUpState.value = SignUpUiState.Error(
                                    AppConstants.FIELD_MOBILE,
                                    "Mobile already registered"
                                )
                                return@launch
                            }

                            // Success -> Trigger OTP screen flow
                            Log.i(TAG, "signUpUser: Proceeding to OTP verification")
                            _signUpState.value = SignUpUiState.Success(
                                message = "Ready to send OTP",
                                phone = phone,
                                role = role,
                                portalType = portalType
                            )
                        },
                        onFailure = { e ->
                            Log.e(TAG, "signUpUser: Repository error", e)
                            _signUpState.value = SignUpUiState.Error("", e.message ?: "Something went wrong")
                        }
                    )
                }
            }
        }
    }

    fun resetState() {
        _signUpState.value = SignUpUiState.Idle
    }
}
