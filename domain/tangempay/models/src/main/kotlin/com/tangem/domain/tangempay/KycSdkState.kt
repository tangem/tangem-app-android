package com.tangem.domain.tangempay

enum class KycSdkState {
    INITIAL,
    INCOMPLETE,
    PENDING,
    TEMPORARILY_DECLINED,
    FINALLY_REJECTED,
    APPROVED,
}