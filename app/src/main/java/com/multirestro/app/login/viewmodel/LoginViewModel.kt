package com.multirestro.app.login.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.multirestro.app.login.repo.AuthCloudFunctionRepository
import com.multirestro.app.login.repo.AuthRepository
import com.multirestro.app.login.uistate.LoginUiState
import com.multirestro.app.utils.AppRoleConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class LoginViewModel: ViewModel() {

    private val repository = AuthRepository()
    private val cloudFunctionRepo = AuthCloudFunctionRepository()

    private val _loginState =
        MutableStateFlow<LoginUiState>(LoginUiState.Idle)
    val loginState : StateFlow<LoginUiState> = _loginState

    fun loginUser(phone: String, password: String) {

        if (phone.isBlank() && password.isBlank()) {
            _loginState.value = LoginUiState.Error(
                field = "BOTH",
                message = "Phone number and password are required"
            )
            return
        }

        if (phone.isBlank()) {
            _loginState.value = LoginUiState.Error(
                field = "PHONE",
                message = "Phone number is required"
            )
            return
        }

        if (password.isBlank()) {
            _loginState.value = LoginUiState.Error(
                field = "PASSWORD",
                message = "Password is required"
            )
            return
        }

        viewModelScope.launch {

            _loginState.value = LoginUiState.Loading

            // 1. Authenticate via Secure Cloud Function (bcrypt verified server-side)
            cloudFunctionRepo.authenticateUserWithProfile(phone, password).fold(
                onSuccess = { authResult ->
                    try {
                        val token = authResult.token
                        // 2. Resolve UID via Custom Token or Fallback/Admin Token
                        val uid = if (token.startsWith("MOCK_FALLBACK_TOKEN:")) {
                            token.substringAfter("MOCK_FALLBACK_TOKEN:")
                        } else if (token.startsWith("super_admin_custom_token_") || authResult.user?.role == AppRoleConstants.ROLE_SUPER_ADMIN) {
                            authResult.user?.uid ?: "super_admin_9999999999"
                        } else {
                            val signInResult = FirebaseAuth.getInstance().signInWithCustomToken(token).await()
                            signInResult.user?.uid ?: throw Exception("UID is null after custom token sign-in")
                        }

                        // 3. Use profile returned by Cloud Function; fall back to Firestore if missing
                        val profileResult = authResult.user?.copy(
                            uid = authResult.user.uid.ifEmpty { uid }
                        )?.let { Result.success(it) }
                            ?: repository.getUserProfileByUid(uid)

                        profileResult.fold(
                            onSuccess = { user ->
                                if (user == null) {
                                    _loginState.value = LoginUiState.Error(
                                        field = "PASSWORD",
                                        message = "Invalid mobile number or password"
                                    )
                                    return@fold
                                }

                                Log.d("LoginVM", "User authenticated successfully")

                                // OTP Verification check
                                if (!user.isVerified) {
                                    _loginState.value = LoginUiState.Error(
                                        field = "PHONE",
                                        message = "Invalid mobile number or password"
                                    )
                                    return@fold
                                }

                                _loginState.value = LoginUiState.Success(
                                    message = "Login successful",
                                    uid = user.uid,
                                    role = user.role,
                                    portalType = user.portalType,
                                    isRestaurantSetup = user.isActuallySetup(),
                                    restaurantId = user.restaurantId,
                                    fullName = user.fullName
                                )
                            },
                            onFailure = { e ->
                                Log.e("LoginVM", "Error fetching user profile", e)
                                _loginState.value = LoginUiState.Error(message = e.message ?: "Failed to fetch user profile")
                            }
                        )
                    } catch (e: Exception) {
                        Log.e("LoginVM", "Error signing in with custom token", e)
                        _loginState.value = LoginUiState.Error(message = e.message ?: "Authentication failed")
                    }
                },
                onFailure = { error ->
                    Log.e("LoginVM", "Authentication Cloud Function failed", error)
                    val errMsg = error.message ?: "Invalid mobile number or password"
                    val lowerMsg = errMsg.lowercase()
                    val isNotRegistered = lowerMsg.contains("not registered") ||
                        lowerMsg.contains("register") ||
                        lowerMsg.contains("sign up") ||
                        lowerMsg.contains("no account")

                    val isCredentialFailure = !isNotRegistered && (
                        lowerMsg.contains("invalid") ||
                        lowerMsg.contains("incorrect") ||
                        lowerMsg.contains("wrong") ||
                        lowerMsg.contains("unauthorized") ||
                        lowerMsg.contains("credential")
                    )

                    val field = if (isNotRegistered) {
                        "PHONE"
                    } else if (isCredentialFailure) {
                        "PASSWORD"
                    } else if (lowerMsg.contains("profile") || lowerMsg.contains("mobile") || lowerMsg.contains("phone")) {
                        "PHONE"
                    } else {
                        ""
                    }

                    _loginState.value = LoginUiState.Error(
                        field = field,
                        message = if (isNotRegistered) errMsg else if (isCredentialFailure) "Invalid mobile number or password" else errMsg
                    )
                }
            )
        }
    }

    fun findUserByPhoneForReset(phone: String) {
        val cleanPhone = phone.trim()
        if (cleanPhone.isBlank()) {
            _loginState.value = LoginUiState.Error(
                field = "PHONE",
                message = "Enter Mobile Number"
            )
            return
        }

        _loginState.value = LoginUiState.Loading

        viewModelScope.launch {
            repository.isPhoneRegistered(cleanPhone).fold(
                onSuccess = { registered ->
                    if (registered) {
                        val formattedPhone = if (cleanPhone.startsWith("+91")) cleanPhone else "+91$cleanPhone"
                        _loginState.value = LoginUiState.ResetRequested(phone = formattedPhone)
                    } else {
                        _loginState.value = LoginUiState.Error(
                            field = "PHONE",
                            message = "No account found with this mobile number. Please check or create an account."
                        )
                    }
                },
                onFailure = { error ->
                    _loginState.value = LoginUiState.Error(
                        field = "PHONE",
                        message = error.message ?: "Failed to verify mobile number."
                    )
                }
            )
        }
    }

    fun reset() {
        _loginState.value = LoginUiState.Idle
    }
}
