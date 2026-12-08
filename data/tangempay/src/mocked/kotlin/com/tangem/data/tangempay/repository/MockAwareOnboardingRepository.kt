package com.tangem.data.tangempay.repository

import com.tangem.spend.datasource.config.TangemPay

import arrow.core.Either
import arrow.core.right
import com.tangem.core.error.UniversalError
import com.tangem.core.remote.config.ApiEnvironment
import com.tangem.core.remote.config.managers.ApiConfigsManager
import com.tangem.data.tangempay.store.TangemPayStorage
import com.tangem.domain.models.tangempay.TangemPayEligibilityType
import com.tangem.domain.models.tangempay.TangemPayCustomerResidency
import com.tangem.domain.models.tangempay.TangemPayProduct
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.AccountFee
import com.tangem.domain.tangempay.model.AccountFeeGroupType
import com.tangem.domain.tangempay.model.CustomerInfo
import com.tangem.domain.tangempay.model.CustomerOrderRequest
import com.tangem.domain.tangempay.repository.OnboardingRepository
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.model.BankCredentials
import com.tangem.domain.tangempay.model.TangemPayInitialCredentials
import com.tangem.domain.tangempay.model.TangemPayInitialData
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.test.mock.tangempay.MockBankCredentials
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/**
 * In MOCK env only skips the NFC-signing enrollment steps (order ids, initial credentials). The
 * customer-facing state — whether a wallet has Tangem Pay ([hasTangemPayInWallet]), KYC status, ACTIVE /
 * INACTIVE, balances ([getCustomerInfo]) — is driven by the WireMock test scenario (authenticated with the
 * synthetic tokens from [com.tangem.data.tangempay.store.MockAwareTangemPayStorage]) rather than hardcoded:
 *  - [hasTangemPayInWallet] delegates to the real repo, so the "existing customer" gate follows the
 *    checkCustomerWalletId mock (the `tangem_pay_eligibility` scenario: `Started` → 404/NotFound →
 *    no Payment account, `PaeraCustomer` → 200 → Payment account);
 *  - [getCustomerInfo] delegates to the real repo (WireMock), so KYC / customer-state scenarios take effect;
 *  - [validateDeeplink] delegates to the real repo, so the `tangem_pay_deeplink_validate` scenario decides
 *    VALID / INVALID.
 */
@Singleton
internal class MockAwareOnboardingRepository @Inject constructor(
    private val real: DefaultOnboardingRepository,
    private val apiConfigsManager: ApiConfigsManager,
    private val tangemPayStorage: TangemPayStorage,
) : OnboardingRepository {

    private val mockVaOrderIds: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()
    private val mockFailedVaOrders: MutableSet<UserWalletId> = ConcurrentHashMap.newKeySet()

    private val isMockMode: Boolean
        get() = apiConfigsManager
            .getEnvironmentConfig(TangemPay.Bff.ID)
            .environment == ApiEnvironment.MOCK

    private val isOrderMockMode: Boolean
        get() = isMockMode && System.getProperty(UITEST_ORDER_FROM_API_KEY) != "1"

    private val isAuthMockMode: Boolean
        get() = isMockMode && System.getProperty(UITEST_REAL_AUTH_KEY) != "1"

    private val isBannerDismissalMockMode: Boolean
        get() = isMockMode && System.getProperty(UITEST_BANNER_DISMISSAL_KEY) != "1"

    private val isSpeiCredentialsMockMode: Boolean
        get() = isMockMode && System.getProperty(UITEST_SPEI_FROM_API_KEY) != "1"

    override suspend fun validateDeeplink(link: String): Either<UniversalError, Boolean> = real.validateDeeplink(link)

    override suspend fun isTangemPayInitialDataProduced(userWalletId: UserWalletId): Boolean {
        if (isMockMode) return true
        return real.isTangemPayInitialDataProduced(userWalletId)
    }

    override suspend fun produceInitialData(userWalletId: UserWalletId) {
        if (isAuthMockMode) {
            // Credentials come from MockAwareTangemPayStorage, but the "this wallet is a Paera customer" flag
            // is the real thing the enrollment writes — without it the wallet keeps the cached 404 answer and
            // no Payment account ever appears after accepting the offer.
            tangemPayStorage.storeCheckCustomerWalletResult(userWalletId = userWalletId, isPaeraCustomer = true)
            return
        }
        real.produceInitialData(userWalletId)
    }

    override suspend fun produceHotInitialData(
        hotWallet: UserWallet.Hot,
        unlockHotWallet: UnlockHotWallet,
    ): Either<Throwable, Unit> {
        if (isAuthMockMode) {
            tangemPayStorage.storeCheckCustomerWalletResult(userWalletId = hotWallet.walletId, isPaeraCustomer = true)
            return Unit.right()
        }
        return real.produceHotInitialData(hotWallet = hotWallet, unlockHotWallet = unlockHotWallet)
    }

    override suspend fun storeInitialData(userWalletId: UserWalletId, initialData: TangemPayInitialData) {
        if (isAuthMockMode) {
            tangemPayStorage.storeCheckCustomerWalletResult(userWalletId = userWalletId, isPaeraCustomer = true)
            return
        }
        real.storeInitialData(userWalletId = userWalletId, initialData = initialData)
    }

    override suspend fun storeInitialCredentials(
        userWalletId: UserWalletId,
        initialCredentials: TangemPayInitialCredentials,
    ) {
        if (isMockMode) return
        real.storeInitialCredentials(userWalletId = userWalletId, initialCredentials = initialCredentials)
    }

    // Delegates to WireMock (via the real repo + synthetic storage tokens) so the customer state — KYC status,
    // ACTIVE/INACTIVE, balances — follows the test scenario instead of a hardcoded "always active" customer.
    // Note: this may be invoked even when `hasTangemPayInWallet` is false (e.g., onboarding/deeplink flows),
    // so tests must provide the corresponding WireMock mappings.
    override suspend fun getCustomerInfo(userWalletId: UserWalletId): Either<TangemPayApiError, CustomerInfo> =
        real.getCustomerInfo(userWalletId)

    override suspend fun getBankCredentials(
        userWalletId: UserWalletId,
        productInstanceId: String,
    ): Either<TangemPayApiError, BankCredentials> = real.getBankCredentials(userWalletId, productInstanceId)

    override suspend fun getAllBankCredentials(
        userWalletId: UserWalletId,
        productInstanceId: String,
    ): Either<TangemPayApiError, List<BankCredentials>> {
        if (!isSpeiCredentialsMockMode) return real.getAllBankCredentials(userWalletId, productInstanceId)
        return real.getBankCredentials(userWalletId, productInstanceId)
            .map { usdCredentials -> listOf(usdCredentials, MockBankCredentials.speiBankCredentials()) }
    }

    override suspend fun getFees(
        userWalletId: UserWalletId,
        product: TangemPayProduct,
        types: Set<AccountFeeGroupType>,
    ): Either<TangemPayApiError, List<AccountFee>> = real.getFees(userWalletId, product, types)

    override suspend fun createOrder(
        userWalletId: UserWalletId,
        request: CustomerOrderRequest.CardIssue,
        idempotencyKey: String,
    ): Either<TangemPayApiError, String> {
        if (isOrderMockMode) return MOCK_ORDER_ID.right()
        return real.createOrder(userWalletId = userWalletId, request = request, idempotencyKey = idempotencyKey)
    }

    override suspend fun createVirtualAccountOrder(
        userWalletId: UserWalletId,
        paymentAccountAddress: String,
        idempotencyKey: String,
    ): Either<TangemPayApiError, String> {
        if (isMockMode) {
            mockVaOrderIds.add(userWalletId)
            return MOCK_VA_ORDER_ID.right()
        }
        return real.createVirtualAccountOrder(userWalletId, paymentAccountAddress, idempotencyKey)
    }

    override suspend fun getVirtualAccountOrderId(userWalletId: UserWalletId): String? {
        if (isMockMode) return MOCK_VA_ORDER_ID.takeIf { userWalletId in mockVaOrderIds }
        return real.getVirtualAccountOrderId(userWalletId)
    }

    override suspend fun storeVirtualAccountOrderId(userWalletId: UserWalletId, vaOrderId: String) {
        if (isMockMode) {
            mockVaOrderIds.add(userWalletId)
            return
        }
        real.storeVirtualAccountOrderId(userWalletId, vaOrderId)
    }

    override suspend fun clearVirtualAccountOrderId(userWalletId: UserWalletId) {
        if (isMockMode) {
            mockVaOrderIds.remove(userWalletId)
            return
        }
        real.clearVirtualAccountOrderId(userWalletId)
    }

    override suspend fun hasVirtualAccountOrderFailed(userWalletId: UserWalletId): Boolean {
        if (isMockMode) return userWalletId in mockFailedVaOrders
        return real.hasVirtualAccountOrderFailed(userWalletId)
    }

    override suspend fun storeVirtualAccountOrderFailed(userWalletId: UserWalletId, isFailed: Boolean) {
        if (isMockMode) {
            if (isFailed) mockFailedVaOrders.add(userWalletId) else mockFailedVaOrders.remove(userWalletId)
            return
        }
        real.storeVirtualAccountOrderFailed(userWalletId, isFailed)
    }

    // The "existing Tangem Pay customer" gate (decides whether an active Payment account — and accounts mode —
    // appears). Delegates to WireMock's checkCustomerWalletId via the real repo (static token, no signing), so it
    // is driven by the `tangem_pay_eligibility` scenario: `Started` (default) → 404/NotFound → no account;
    // `PaeraCustomer` → 200 → account. Generic UI tests never set the scenario, so they stay Payment-free.
    override suspend fun hasTangemPayInWallet(userWalletId: UserWalletId): Either<TangemPayApiError, Boolean> =
        real.hasTangemPayInWallet(userWalletId)

    override suspend fun checkCustomerEligibility(): List<TangemPayEligibilityType> =
        real.checkCustomerEligibility()

    override suspend fun getCustomerEligibility(): List<TangemPayEligibilityType>? =
        real.getCustomerEligibility()

    override suspend fun fetchCustomerEligibility(
        userWalletId: UserWalletId,
    ): Either<TangemPayApiError, List<TangemPayEligibilityType>> = real.fetchCustomerEligibility(userWalletId)

    override fun getSavedCustomerInfo(userWalletId: UserWalletId): CustomerInfo? =
        real.getSavedCustomerInfo(userWalletId)

    override fun isMainOnboardingBannerHidden(userWalletId: UserWalletId): Flow<Boolean> {
        if (isBannerDismissalMockMode) return flowOf(false)
        return real.isMainOnboardingBannerHidden(userWalletId)
    }

    override suspend fun setHideMainOnboardingBanner(userWalletId: UserWalletId) {
        if (isBannerDismissalMockMode) return
        real.setHideMainOnboardingBanner(userWalletId)
    }

    // Not short-circuited in MOCK env: the account removal is only observable through what this call does —
    // the pay-enabled request against WireMock, clearing the wallet's Tangem Pay data and storing the empty
    // payment-account status that hides the block. The synthetic order ids are part of that data, so they go
    // with it — otherwise a later refresh would keep replaying the removed account's enrollment.
    override suspend fun disableTangemPay(userWalletId: UserWalletId): Either<TangemPayApiError, Unit> =
        real.disableTangemPay(userWalletId).onRight {
            mockVaOrderIds.remove(userWalletId)
        }

    // Follows the flag the customer-state mock writes (FORMER / all product instances DEACTIVATED), so a
    // removed account stays hidden across a restart instead of reappearing.
    override suspend fun isTangemPayDeactivated(userWalletId: UserWalletId): Boolean =
        real.isTangemPayDeactivated(userWalletId)

    override suspend fun storeCustomerResidency(userWalletId: UserWalletId, residency: TangemPayCustomerResidency) =
        real.storeCustomerResidency(userWalletId, residency)

    override suspend fun getCustomerResidency(userWalletId: UserWalletId): TangemPayCustomerResidency? =
        real.getCustomerResidency(userWalletId)

    override suspend fun clearCustomerResidency(userWalletId: UserWalletId) =
        real.clearCustomerResidency(userWalletId)

    private companion object {
        const val UITEST_ORDER_FROM_API_KEY = "uitest.tangempay.onboarding_order_from_api"
        const val UITEST_REAL_AUTH_KEY = "uitest.tangempay.real_auth"
        const val UITEST_BANNER_DISMISSAL_KEY = "uitest.tangempay.banner_dismissal"
        const val UITEST_SPEI_FROM_API_KEY = "uitest.tangempay.spei_from_api"
        const val MOCK_ORDER_ID = "mock-order-id"
        const val MOCK_VA_ORDER_ID = "mock-va-order-id"
    }
}