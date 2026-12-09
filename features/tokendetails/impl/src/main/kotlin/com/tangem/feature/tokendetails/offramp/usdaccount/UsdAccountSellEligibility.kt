package com.tangem.feature.tokendetails.offramp.usdaccount

import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.settings.usercountry.FetchUserCountryUseCase
import com.tangem.domain.settings.usercountry.GetUserCountryUseCase
import com.tangem.domain.tangempay.TangemPayEligibilityManager
import com.tangem.domain.tangempay.usecase.CheckTangemPayEligibilityUseCase
import javax.inject.Inject

internal class UsdAccountSellEligibility @Inject constructor(
    private val walletEligibility: TangemPayEligibilityManager,
    private val getUserCountry: GetUserCountryUseCase,
    private val fetchUserCountry: FetchUserCountryUseCase,
    private val checkEligibility: CheckTangemPayEligibilityUseCase,
) {

    suspend fun isEligible(userWalletId: UserWalletId): Boolean {
        val countryCode = getCountryCode() ?: return false
        val isRegionEligible = checkEligibility(
            product = TangemPayProduct.BANKING_ACCOUNT,
            countryCode = countryCode.uppercase(),
            regionCode = null,
        ).getOrNull()?.isAvailable == true
        if (!isRegionEligible) return false
        return walletEligibility
            .getCompatibleWalletsIds(shouldExcludePaeraCustomers = false)
            .contains(userWalletId)
    }

    private suspend fun getCountryCode(): String? {
        getUserCountry.invokeSync().getOrNull()?.let { return it.code }
        return fetchUserCountry().getOrNull()?.let { getUserCountry.invokeSync().getOrNull()?.code }
    }
}