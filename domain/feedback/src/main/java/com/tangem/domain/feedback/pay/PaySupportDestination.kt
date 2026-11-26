package com.tangem.domain.feedback.pay

enum class PaySupportDestination(val address: String, val analyticsValue: String) {
    DESK(address = "support@tangempay.com", analyticsValue = "desk"),
    L1(address = "support@tangem.com", analyticsValue = "l1"),
}