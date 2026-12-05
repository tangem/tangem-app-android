package com.tangem.features.txhistory.model

import arrow.core.Either
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.express.models.ExchangeTransaction
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.SupportChatSwapInfo
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.model.ExpressTx
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.converter.Converter
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import kotlinx.coroutines.test.runTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapSupportChatOpenerTest {

    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val infoConverter: Converter<ExchangeTransaction, SupportChatSwapInfo> = mockk()
    private val exchangeTransaction: ExchangeTransaction = mockk()
    private val swap: ExpressTx.Swap = mockk()

    private val opener = SwapSupportChatOpener(getWalletMetaInfoUseCase, router, infoConverter)

    @BeforeEach
    fun resetMocks() {
        clearMocks(getWalletMetaInfoUseCase, router, infoConverter, exchangeTransaction, swap)
        every { swap.tx } returns exchangeTransaction
        every { infoConverter.convert(exchangeTransaction) } returns SWAP_INFO
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN wallet info result WHEN open THEN support chat is pushed for the swap`(model: OpenModel) = runTest {
        // Arrange
        coEvery { getWalletMetaInfoUseCase(USER_WALLET_ID) } returns model.metaInfoResult

        // Act
        opener.open(userWalletId = USER_WALLET_ID, swap = swap)

        // Assert
        val expectedRoute = UsedeskFeatureEntry(
            walletMetaInfo = model.expectedMetaInfo,
            source = AnalyticsParam.ScreensSources.Swap,
            swap = SWAP_INFO,
        )
        verify(exactly = 1) { router.push(expectedRoute) }
    }

    private fun provideTestModels() = listOf(
        OpenModel(
            name = "wallet info loaded",
            metaInfoResult = Either.Right(META_INFO),
            expectedMetaInfo = META_INFO,
        ),
        OpenModel(
            name = "wallet info failed, chat opens with the wallet id only",
            metaInfoResult = Either.Left(IllegalStateException("backup status unavailable")),
            expectedMetaInfo = WalletMetaInfo(userWalletId = USER_WALLET_ID),
        ),
    )

    data class OpenModel(
        val name: String,
        val metaInfoResult: Either<Throwable, WalletMetaInfo>,
        val expectedMetaInfo: WalletMetaInfo,
    ) {
        override fun toString(): String = name
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId(stringValue = "00")
        val META_INFO = WalletMetaInfo(userWalletId = USER_WALLET_ID, cardId = "AB01", isImported = true)
        val SWAP_INFO = SupportChatSwapInfo(
            swapId = "swap-1",
            details = "Provider: provider-x",
            route = "From: ETH / ethereum / native",
            amounts = "From amount: 1.5 (decimals 18)",
            hashes = "Payin hash: 0xPAYIN",
            addresses = "Payout address: 0xPAYOUT",
        )
    }
}