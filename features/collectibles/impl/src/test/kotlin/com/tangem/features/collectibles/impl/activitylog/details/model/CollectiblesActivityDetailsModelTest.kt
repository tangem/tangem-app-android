package com.tangem.features.collectibles.impl.activitylog.details.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import android.text.format.DateFormat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.core.navigation.Router
import com.tangem.core.navigation.url.UrlOpener
import com.tangem.core.ui.clipboard.ClipboardManager
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.usecase.GetCollectibleActivityEventUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.usecase.GetExplorerTransactionUrlUseCase
import com.tangem.feature.usedesk.api.UsedeskFeatureEntry
import com.tangem.features.collectibles.impl.activitylog.details.CollectiblesActivityDetailsComponent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent.ActivityType
import com.tangem.features.collectibles.impl.support.CollectiblesSupportChatRouteFactory
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesActivityDetailsModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()
    private val getActivityEventUseCase: GetCollectibleActivityEventUseCase = mockk()
    private val router: Router = mockk(relaxed = true)
    private val supportChatRouteFactory: CollectiblesSupportChatRouteFactory = mockk()
    private val supportChatRoute: UsedeskFeatureEntry = mockk()
    private val callback: CollectiblesActivityDetailsComponent.ModelCallback = mockk(relaxed = true)

    @BeforeAll
    fun mockDateFormat() {
        mockkStatic(DateFormat::class)
        every { DateFormat.getBestDateTimePattern(any(), any()) } answers { secondArg() }
    }

    @AfterAll
    fun unmockDateFormat() {
        unmockkStatic(DateFormat::class)
    }

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            analyticsEventHandler,
            getBalanceHidingSettingsUseCase,
            getActivityEventUseCase,
            router,
            supportChatRouteFactory,
            callback,
        )
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN get assistance clicked THEN the chat opens with its operation id`(
        model: GetAssistanceModel,
    ) = runTest {
        // Arrange
        coEvery { getActivityEventUseCase(WALLET_ID, EVENT_ID) } returns model.event
        coEvery { supportChatRouteFactory.create(WALLET_ID, failedTxId = any()) } returns supportChatRoute
        val detailsModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        requireNotNull(detailsModel.uiState.value).onGetAssistanceClick()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { supportChatRouteFactory.create(WALLET_ID, failedTxId = model.expectedSubject) }
        verify(exactly = 1) { router.push(supportChatRoute, onComplete = any()) }
        detailsModel.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN an event WHEN get assistance clicked THEN get assistance screen opened is sent with its type`(
        model: GetAssistanceModel,
    ) = runTest {
        // Arrange
        coEvery { getActivityEventUseCase(WALLET_ID, EVENT_ID) } returns model.event
        coEvery { supportChatRouteFactory.create(WALLET_ID, failedTxId = any()) } returns supportChatRoute
        val detailsModel = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        requireNotNull(detailsModel.uiState.value).onGetAssistanceClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.GetAssistanceScreenOpened(
                    source = CollectiblesAnalyticsEvent.SupportSource.ActivityLog,
                    type = model.expectedType,
                ),
            )
        }
        detailsModel.onDestroy()
    }

    private fun provideTestModels() = listOf(
        GetAssistanceModel(
            event = CollectibleActivityEvent.PackPurchased(
                id = "pack-purchased:spin",
                occurredAt = OCCURRED_AT,
                txId = "spin",
                txHash = "purchaseHash",
                amount = BigDecimal("51"),
                machineName = "Pokemon 150",
            ),
            expectedSubject = "spin",
            expectedType = ActivityType.PurchasePack,
        ),
        GetAssistanceModel(
            event = CollectibleActivityEvent.ManualBuyback(
                id = "buyback-manual:buyback",
                occurredAt = OCCURRED_AT,
                txId = "buyback",
                txHash = "buybackHash",
                amount = BigDecimal("42.50"),
                card = CollectibleActivityEvent.Card(year = "2000", serialNumber = "236", cardName = "Tom Brady"),
            ),
            expectedSubject = "buyback",
            expectedType = ActivityType.ManualBuyback,
        ),
        GetAssistanceModel(
            event = CollectibleActivityEvent.FundsAdded(
                id = "depositHash",
                occurredAt = OCCURRED_AT,
                txId = "depositHash",
                txHash = "depositHash",
                amount = BigDecimal("500"),
                fromAddress = "sender",
            ),
            expectedSubject = "depositHash",
            expectedType = ActivityType.AddFunds,
        ),
    )

    data class GetAssistanceModel(
        val event: CollectibleActivityEvent,
        val expectedSubject: String,
        val expectedType: ActivityType,
    )

    private fun createModel(testScope: TestScope) = CollectiblesActivityDetailsModel(
        analyticsEventHandler = analyticsEventHandler,
        paramsContainer = MutableParamsContainer(
            CollectiblesActivityDetailsComponent.Params(userWalletId = WALLET_ID, eventId = EVENT_ID, callback = callback),
        ),
        getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
        getActivityEventUseCase = getActivityEventUseCase,
        router = router,
        collectiblesAccountStatusSupplier = mockk<CollectiblesAccountStatusSupplier>(),
        getExplorerTransactionUrlUseCase = mockk<GetExplorerTransactionUrlUseCase>(),
        supportChatRouteFactory = supportChatRouteFactory,
        clipboardManager = mockk<ClipboardManager>(),
        messageSender = mockk<UiMessageSender>(),
        urlOpener = mockk<UrlOpener>(),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
    )

    private companion object {
        val WALLET_ID = UserWalletId("011")
        const val EVENT_ID = "event"
        val OCCURRED_AT: Instant = Instant.parse("2026-11-26T12:34:56Z")
    }
}