package com.tangem.features.feed.components.v2.blocks.model

import androidx.compose.runtime.Stable
import com.tangem.core.decompose.di.ModelScoped
import com.tangem.core.decompose.model.Model
import com.tangem.core.navigation.FeatureEntry
import com.tangem.domain.account.supplier.MultiAccountListSupplier
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.kyc.KycOrigin
import com.tangem.domain.models.kyc.KycSource
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import com.tangem.features.tangempay.components.TangemPayOnboardingFeatureEntry.TangemPayOnboarding
import com.tangem.features.tangempay.eligibility.TangemPayEligibilityFeatureEntry
import com.tangem.utils.coroutines.CoroutineDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

/**
 * Whether the Tangem Pay pitch is worth making, and where it leads: at least one wallet can still be offered Pay
 * and none is already a customer. A customer who passed onboarding but not KYC counts as offerable — the pitch
 * leads them back to the step they stopped at instead of showing the onboarding again.
 *
 * Only wallets that actually carry an [Account.Payment] are asked for a status, so a user without
 * Tangem Pay never spins up a payment pipeline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Stable
@ModelScoped
internal class TangemPayBlockModel @Inject constructor(
    override val dispatchers: CoroutineDispatcherProvider,
    multiAccountListSupplier: MultiAccountListSupplier,
    paymentAccountStatusSupplier: PaymentAccountStatusSupplier,
) : Model() {

    /** The screen a tap opens, `null` while the pitch has nothing to offer. */
    val route: StateFlow<FeatureEntry?> =
        multiAccountListSupplier()
            .map { lists ->
                lists.filter { list -> list.accounts.any { it is Account.Payment } }.map { it.userWalletId }
            }
            .distinctUntilChanged()
            .flatMapLatest { walletIds ->
                if (walletIds.isEmpty()) {
                    flowOf(null)
                } else {
                    combine(
                        flows = walletIds.map { walletId ->
                            paymentAccountStatusSupplier(walletId)
                                .map { status -> walletId to status.value.toPromoEligibility() }
                                .onStart { emit(walletId to PromoEligibility.NOT_AVAILABLE) }
                        },
                    ) { eligibilities -> eligibilities.toRoute() }
                }
            }
            .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = null)

    val isVisible: StateFlow<Boolean> = route
        .map { route -> route != null }
        .stateIn(scope = modelScope, started = SharingStarted.Eagerly, initialValue = false)
}

private enum class PromoEligibility { CAN_OFFER, RESIDENCY_REQUIRED, IN_KYC, NOT_AVAILABLE, ALREADY_CUSTOMER }

private fun PaymentAccountStatusValue.toPromoEligibility(): PromoEligibility = when (this) {
    is PaymentAccountStatusValue.NotCreated -> PromoEligibility.CAN_OFFER
    is PaymentAccountStatusValue.KycRequired -> PromoEligibility.RESIDENCY_REQUIRED
    is PaymentAccountStatusValue.UnderReview -> PromoEligibility.IN_KYC
    is PaymentAccountStatusValue.Empty -> PromoEligibility.NOT_AVAILABLE
    is PaymentAccountStatusValue.Loading,
    is PaymentAccountStatusValue.Verified,
    is PaymentAccountStatusValue.Loaded,
    is PaymentAccountStatusValue.Deactivated,
    is PaymentAccountStatusValue.Error,
    -> PromoEligibility.ALREADY_CUSTOMER
}

/**
 * The wallet furthest along wins: one already in KYC resumes it, one that passed onboarding but not the residency
 * step opens that step (the screen right before KYC, as the wallet screen does), and only then is a fresh
 * onboarding offered.
 */
private fun Array<Pair<UserWalletId, PromoEligibility>>.toRoute(): FeatureEntry? {
    if (any { (_, eligibility) -> eligibility == PromoEligibility.ALREADY_CUSTOMER }) return null

    fun walletWith(eligibility: PromoEligibility): UserWalletId? = firstOrNull { it.second == eligibility }?.first

    val walletInKyc = walletWith(PromoEligibility.IN_KYC)
    val walletBeforeResidency = walletWith(PromoEligibility.RESIDENCY_REQUIRED)

    return when {
        walletInKyc != null -> TangemPayOnboarding(
            mode = TangemPayOnboarding.Mode.ContinueOnboarding(
                userWalletId = walletInKyc,
                kycOrigin = KycOrigin(source = KycSource.ONBOARDING, kycCase = null),
            ),
        )
        walletBeforeResidency != null -> TangemPayEligibilityFeatureEntry(userWalletId = walletBeforeResidency)
        walletWith(PromoEligibility.CAN_OFFER) != null -> TangemPayOnboarding(
            mode = TangemPayOnboarding.Mode.FromBannerOnMain,
        )
        else -> null
    }
}