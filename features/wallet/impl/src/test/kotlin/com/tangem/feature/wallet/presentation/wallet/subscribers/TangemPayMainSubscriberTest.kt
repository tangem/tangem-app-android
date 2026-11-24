package com.tangem.feature.wallet.presentation.wallet.subscribers

import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.moneyaccount.flow.MoneyAccountStatusSupplier
import com.tangem.domain.moneyaccount.usecase.RunTangemPayMainSyncUseCase
import com.tangem.domain.tangempay.flow.PaymentAccountStatusSupplier
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class TangemPayMainSubscriberTest {

    private val userWallet: UserWallet = mockk { every { walletId } returns UserWalletId("01") }
    private val runTangemPayMainSyncUseCase: RunTangemPayMainSyncUseCase = mockk()
    private val paymentAccountStatusSupplier: PaymentAccountStatusSupplier = mockk()
    private val moneyAccountStatusSupplier: MoneyAccountStatusSupplier = mockk()

    @Test
    fun `GIVEN wallet WHEN subscribed THEN tangem pay sync started for wallet`() = runTest {
        // Arrange
        every { runTangemPayMainSyncUseCase(userWallet) } returns emptyFlow()
        every { paymentAccountStatusSupplier(userWalletId = userWallet.walletId) } returns emptyFlow()
        every { moneyAccountStatusSupplier(userWalletId = userWallet.walletId) } returns emptyFlow()

        // Act
        TangemPayMainSubscriber(
            userWallet = userWallet,
            runTangemPayMainSyncUseCase = runTangemPayMainSyncUseCase,
            paymentAccountStatusSupplier = paymentAccountStatusSupplier,
            moneyAccountStatusSupplier = moneyAccountStatusSupplier,
            analytics = mockk(relaxed = true),
        ).subscribe(
            coroutineScope = backgroundScope + UnconfinedTestDispatcher(testScheduler),
            dispatchers = UnconfinedTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { runTangemPayMainSyncUseCase(userWallet) }
    }
}