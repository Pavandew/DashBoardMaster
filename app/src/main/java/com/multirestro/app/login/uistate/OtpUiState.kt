package com.multirestro.app.login.uistate

sealed class OtpUiState {

    object Idle : OtpUiState()

    object Sending : OtpUiState()

    object Verifying : OtpUiState()

    object Loading : OtpUiState()

    object CodeSent : OtpUiState()

    data class Verified(val uid: String) : OtpUiState()

    data class Error(
        val message: String
    ) : OtpUiState()
}
