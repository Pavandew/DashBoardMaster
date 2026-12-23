package com.multirestro.app.subscription.payment

import com.multirestro.app.subscription.models.PaymentGateway
import com.multirestro.app.subscription.models.PaymentResultPayload

interface PaymentGatewayListener {
    fun onPaymentSuccess(payload: PaymentResultPayload)
    fun onPaymentFailure(gateway: PaymentGateway, code: Int, description: String?)
}
