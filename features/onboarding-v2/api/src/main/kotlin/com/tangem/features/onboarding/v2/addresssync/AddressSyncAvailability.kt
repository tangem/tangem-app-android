package com.tangem.features.onboarding.v2.addresssync

import com.tangem.domain.models.scan.ScanResponse

interface AddressSyncAvailability {

    fun isAvailable(scanResponse: ScanResponse): Boolean
}