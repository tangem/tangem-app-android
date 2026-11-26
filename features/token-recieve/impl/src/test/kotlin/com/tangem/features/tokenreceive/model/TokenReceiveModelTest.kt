package com.tangem.features.tokenreceive.model

import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.toNetworkId
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.feedback.GetWalletMetaInfoUseCase
import com.tangem.domain.feedback.models.WalletMetaInfo
import com.tangem.domain.models.TokenReceiveConfig
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tokens.model.analytics.TokenReceiveNewAnalyticsEvent
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.tokenreceive.TokenReceiveComponent
import com.tangem.features.tokenreceive.TokenReceiveFeatureToggles
import com.tangem.features.tokenreceive.experiment.GetAddFundsUpdateVariantUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class TokenReceiveModelTest {

    private val featureToggles: TokenReceiveFeatureToggles = mockk()
    private val abTestsManager: ABTestsManager = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxUnitFun = true)
    private val getWalletMetaInfoUseCase: GetWalletMetaInfoUseCase = mockk()
    private val router: Router = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(featureToggles, abTestsManager, analyticsEventHandler, getWalletMetaInfoUseCase, router)
    }

    @Test
    fun `GIVEN wallet meta info WHEN need help clicked THEN support chat opened over receive which stays open`() {
        // Arrange
        val metaInfo = givenSupportChatOpens()
        var dismissCount = 0
        val receiveModel = createModel(isNewScreenAllowed = true, onDismiss = { dismissCount++ })
        val helperEvents = receiveModel.collectHelperSlot()

        // Act
        receiveModel.onNeedHelpClick()

        // Assert
        verify(exactly = 1) {
            router.push(
                route = UsedeskFeatureEntry(walletMetaInfo = metaInfo, source = AnalyticsParam.ScreensSources.Receive),
                onComplete = any(),
            )
        }
        assertThat(dismissCount).isEqualTo(0)
        assertThat(helperEvents).isEmpty()
        receiveModel.onDestroy()
    }

    @Test
    fun `GIVEN support chat opened WHEN receive leaves composition THEN helper sheet closes behind the chat`() {
        // Arrange
        givenSupportChatOpens()
        val receiveModel = createModel(isNewScreenAllowed = true)
        val helperEvents = receiveModel.collectHelperSlot()
        receiveModel.onNeedHelpClick()

        // Act
        receiveModel.onBottomSheetLeftComposition()

        // Assert
        assertThat(helperEvents).containsExactly(null)
        receiveModel.onDestroy()
    }

    @Test
    fun `GIVEN no support chat WHEN receive leaves composition THEN helper sheet stays`() {
        // Arrange
        every { featureToggles.isAddFundsReceiveEnabled } returns true
        every { abTestsManager.getCachedValue(EXPERIMENT_KEY) } returns "treatment"
        val receiveModel = createModel(isNewScreenAllowed = true)
        val helperEvents = receiveModel.collectHelperSlot()

        // Act
        receiveModel.onBottomSheetLeftComposition()

        // Assert
        assertThat(helperEvents).isEmpty()
        receiveModel.onDestroy()
    }

    @Test
    fun `GIVEN new receive screen WHEN how to receive clicked THEN how to receive event sent`() {
        // Arrange
        every { featureToggles.isAddFundsReceiveEnabled } returns true
        every { abTestsManager.getCachedValue(EXPERIMENT_KEY) } returns "treatment"
        val receiveModel = createModel(isNewScreenAllowed = true)

        // Act
        receiveModel.onHowToReceiveClick(address = "bc1qreceive")

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                TokenReceiveNewAnalyticsEvent.ButtonHowToReceive(token = "BTC", blockchainName = "Bitcoin"),
            )
        }
        receiveModel.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN toggle entry point and variant WHEN model created THEN new screen shown only for treatment`(
        model: ScreenModel,
    ) {
        // Arrange
        every { featureToggles.isAddFundsReceiveEnabled } returns model.isToggleEnabled
        every { abTestsManager.getCachedValue(EXPERIMENT_KEY) } returns model.cachedVariant

        // Act
        val receiveModel = createModel(isNewScreenAllowed = model.isNewScreenAllowed)

        // Assert
        assertThat(receiveModel.isNewScreenShown).isEqualTo(model.expectedNewScreen)
        verify(exactly = model.expectedVariantReads) { abTestsManager.getCachedValue(EXPERIMENT_KEY) }
        receiveModel.onDestroy()
    }

    private fun provideTestModels() = listOf(
        ScreenModel(
            isToggleEnabled = true,
            isNewScreenAllowed = true,
            cachedVariant = "treatment",
            expectedNewScreen = true,
            expectedVariantReads = 1,
        ),
        ScreenModel(
            isToggleEnabled = true,
            isNewScreenAllowed = true,
            cachedVariant = "control",
            expectedNewScreen = false,
            expectedVariantReads = 1,
        ),
        ScreenModel(
            isToggleEnabled = true,
            isNewScreenAllowed = true,
            cachedVariant = null,
            expectedNewScreen = false,
            expectedVariantReads = 1,
        ),
        ScreenModel(
            isToggleEnabled = false,
            isNewScreenAllowed = true,
            cachedVariant = "treatment",
            expectedNewScreen = false,
            expectedVariantReads = 0,
        ),
        ScreenModel(
            isToggleEnabled = true,
            isNewScreenAllowed = false,
            cachedVariant = "treatment",
            expectedNewScreen = false,
            expectedVariantReads = 0,
        ),
    )

    data class ScreenModel(
        val isToggleEnabled: Boolean,
        val isNewScreenAllowed: Boolean,
        val cachedVariant: String?,
        val expectedNewScreen: Boolean,
        val expectedVariantReads: Int,
    )

    private fun givenSupportChatOpens(): WalletMetaInfo {
        every { featureToggles.isAddFundsReceiveEnabled } returns true
        every { abTestsManager.getCachedValue(EXPERIMENT_KEY) } returns "treatment"
        val metaInfo = WalletMetaInfo(userWalletId = UserWalletId("011"))
        coEvery { getWalletMetaInfoUseCase(UserWalletId("011")) } returns metaInfo.right()
        every { router.push(any(), any()) } answers { secondArg<(Boolean) -> Unit>().invoke(true) }
        return metaInfo
    }

    private fun TokenReceiveModel.collectHelperSlot(): List<String?> {
        val events = mutableListOf<String?>()
        receiveHelperNavigation.subscribe { event -> events += event.transformer("bc1qreceive") }
        return events
    }

    private fun createModel(isNewScreenAllowed: Boolean, onDismiss: () -> Unit = {}) = TokenReceiveModel(
        clipboardManager = mockk(),
        shareManager = mockk(),
        getReverseResolvedEnsAddressUseCase = mockk(),
        saveViewedTokenReceiveWarningUseCase = mockk(),
        paramsContainer = MutableParamsContainer(
            TokenReceiveComponent.Params(
                config = TokenReceiveConfig(
                    shouldShowWarning = false,
                    cryptoCurrency = createBitcoin(),
                    userWalletId = UserWalletId("011"),
                    shouldShowMemoDisclaimer = false,
                    receiveAddress = emptyList(),
                ),
                onDismiss = onDismiss,
                isNewScreenAllowed = isNewScreenAllowed,
            ),
        ),
        dispatchers = TestingCoroutineDispatcherProvider(),
        analyticsEventHandler = analyticsEventHandler,
        featureToggles = featureToggles,
        getAddFundsUpdateVariant = GetAddFundsUpdateVariantUseCase(abTestsManager),
        getWalletMetaInfoUseCase = getWalletMetaInfoUseCase,
        router = router,
    )

    private fun createBitcoin(): CryptoCurrency.Coin {
        val blockchain = Blockchain.Bitcoin
        return CryptoCurrency.Coin(
            id = CryptoCurrency.ID(
                prefix = CryptoCurrency.ID.Prefix.COIN_PREFIX,
                body = CryptoCurrency.ID.Body.NetworkId(blockchain.toNetworkId()),
                suffix = CryptoCurrency.ID.Suffix.RawID(blockchain.id),
            ),
            network = Network(
                id = Network.ID(value = blockchain.toNetworkId(), derivationPath = Network.DerivationPath.None),
                name = blockchain.fullName,
                currencySymbol = blockchain.currency,
                derivationPath = Network.DerivationPath.None,
                isTestnet = false,
                standardType = Network.StandardType.Unspecified(blockchain.name),
                hasFiatFeeRate = true,
                canHandleTokens = false,
                transactionExtrasType = Network.TransactionExtrasType.NONE,
                nameResolvingType = Network.NameResolvingType.NONE,
            ),
            name = blockchain.fullName,
            symbol = blockchain.currency,
            decimals = 8,
            iconUrl = null,
            isCustom = false,
        )
    }

    private companion object {
        const val EXPERIMENT_KEY = "twi_1958_add_funds_update"
    }
}