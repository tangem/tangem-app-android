package com.tangem.domain.staking.toggles

import com.tangem.domain.staking.model.StakingIntegrationID

interface StakingFeatureToggles {

    val isTransactionValidationV2Enabled: Boolean

    fun isIntegrationEnabled(integrationId: StakingIntegrationID): Boolean
}