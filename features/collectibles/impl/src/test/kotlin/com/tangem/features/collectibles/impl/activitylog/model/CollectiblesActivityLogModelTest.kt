package com.tangem.features.collectibles.impl.activitylog.model

import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.core.decompose.ui.UiMessageSender
import com.tangem.domain.balancehiding.GetBalanceHidingSettingsUseCase
import com.tangem.domain.collectibles.activitylog.CollectiblesActivityLogManager
import com.tangem.domain.collectibles.models.CollectibleActivityEvent
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState
import com.tangem.domain.collectibles.models.CollectiblesActivityLogState.NextPage
import com.tangem.domain.collectibles.usecase.ClearShownCollectibleActivityEventsUseCase
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.core.ui.ds2.transactionrow.TangemTransactionRow
import com.tangem.features.collectibles.impl.activitylog.CollectiblesActivityLogComponent
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ActivityItemUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.ContentUM
import com.tangem.features.collectibles.impl.activitylog.ui.state.CollectiblesActivityLogUM.NextPageUM
import com.tangem.test.core.ProvideTestModels
import com.tangem.features.collectibles.impl.common.analytics.CollectiblesAnalyticsEvent
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesActivityLogModelTest {

    private val analyticsEventHandler: AnalyticsEventHandler = mockk(relaxed = true)

    private val router: Router = mockk(relaxed = true)
    private val messageSender: UiMessageSender = mockk(relaxed = true)
    private val activityLogManagerFactory: CollectiblesActivityLogManager.Factory = mockk()
    private val clearShownActivityEventsUseCase: ClearShownCollectibleActivityEventsUseCase = mockk(relaxed = true)
    private val getBalanceHidingSettingsUseCase: GetBalanceHidingSettingsUseCase = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(analyticsEventHandler)
    }

    @Test
    fun `GIVEN the activity log WHEN model created THEN activity log screen opened is sent`() = runTest {
        // Act
        val activityLogModel = createModel(state = CollectiblesActivityLogState.Loading)

        // Assert
        verify(exactly = 1) { analyticsEventHandler.send(CollectiblesAnalyticsEvent.ActivityLogScreenOpened()) }
        activityLogModel.onDestroy()
    }

    @Test
    fun `GIVEN a funds added event WHEN it is clicked THEN activity log item opened is sent with its type`() = runTest {
        // Arrange
        val activityLogModel = createModel(state = content(events = listOf(EVENT)))
        val row = (activityLogModel.uiState.value.content as ContentUM.Content).items
            .filterIsInstance<ActivityItemUM.Event>()
            .single()
            .row as TangemTransactionRow.State.Content

        // Act
        requireNotNull(row.onClick).invoke()

        // Assert
        verify(exactly = 1) {
            analyticsEventHandler.send(
                CollectiblesAnalyticsEvent.ActivityLogItemOpened(CollectiblesAnalyticsEvent.ActivityType.AddFunds),
            )
        }
        activityLogModel.onDestroy()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a log state WHEN the model maps it THEN the screen shows the matching content`(model: ContentModel) =
        runTest {
            // Arrange
            val activityLogModel = createModel(state = model.state)

            // Act
            val actual = activityLogModel.uiState.value.content

            // Assert
            assertThat(actual::class).isEqualTo(model.expectedContent::class)
            if (actual is ContentUM.Content) {
                assertThat(actual.nextPage::class).isEqualTo(model.expectedNextPage!!::class)
            }
            activityLogModel.onDestroy()
        }

    private fun provideTestModels() = listOf(
        ContentModel(state = CollectiblesActivityLogState.Loading, expectedContent = ContentUM.Loading),
        ContentModel(
            state = CollectiblesActivityLogState.Error(IllegalStateException("rpc")),
            expectedContent = ContentUM.Error(onReloadClick = {}),
        ),
        ContentModel(state = content(events = emptyList()), expectedContent = ContentUM.Empty),
        ContentModel(
            state = content(events = emptyList(), isRefreshing = true),
            expectedContent = ContentUM.Empty,
        ),
        ContentModel(
            state = content(events = listOf(EVENT)),
            expectedContent = CONTENT,
            expectedNextPage = NextPageUM.Idle,
        ),
        ContentModel(
            state = content(events = listOf(EVENT), isRefreshing = true),
            expectedContent = CONTENT,
            expectedNextPage = NextPageUM.Loading,
        ),
        ContentModel(
            state = content(events = listOf(EVENT), isRefreshFailed = true),
            expectedContent = CONTENT,
            expectedNextPage = NextPageUM.Idle,
        ),
        ContentModel(
            state = content(events = listOf(EVENT), nextPage = NextPage.Failed),
            expectedContent = CONTENT,
            expectedNextPage = NextPageUM.Error(onRetryClick = {}),
        ),
    )

    data class ContentModel(
        val state: CollectiblesActivityLogState,
        val expectedContent: ContentUM,
        val expectedNextPage: NextPageUM? = null,
    )

    private fun TestScope.createModel(state: CollectiblesActivityLogState): CollectiblesActivityLogModel {
        val activityLog: CollectiblesActivityLogManager = mockk {
            every { this@mockk.state } returns flowOf(state)
            coEvery { refresh() } returns Unit
            coEvery { loadMore() } returns Unit
        }
        every { activityLogManagerFactory.create(userWalletId = USER_WALLET_ID, scope = any()) } returns activityLog
        every { getBalanceHidingSettingsUseCase.isBalanceHidden() } returns flowOf(false)

        return CollectiblesActivityLogModel(

            analyticsEventHandler = analyticsEventHandler,
            paramsContainer = MutableParamsContainer(CollectiblesActivityLogComponent.Params(USER_WALLET_ID)),
            router = router,
            messageSender = messageSender,
            activityLogManagerFactory = activityLogManagerFactory,
            clearShownActivityEventsUseCase = clearShownActivityEventsUseCase,
            getBalanceHidingSettingsUseCase = getBalanceHidingSettingsUseCase,
            dispatchers = createTestingCoroutineDispatcherProvider(),
        ).also { advanceUntilIdle() }
    }

    private fun content(
        events: List<CollectibleActivityEvent>,
        isRefreshing: Boolean = false,
        isRefreshFailed: Boolean = false,
        nextPage: NextPage = NextPage.Idle,
    ) = CollectiblesActivityLogState.Content(
        events = events,
        isRefreshing = isRefreshing,
        isRefreshFailed = isRefreshFailed,
        nextPage = nextPage,
    )

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        val EVENT = CollectibleActivityEvent.FundsAdded(
            id = "tx",
            // Not today or yesterday: those are worded by android.text.format.DateUtils, a stub on the JVM
            occurredAt = Instant.parse("2025-01-15T12:00:00Z"),
            txId = "tx",
            txHash = "tx",
            amount = BigDecimal("10"),
            fromAddress = "sender",
        )
        val CONTENT = ContentUM.Content(items = persistentListOf(), nextPage = NextPageUM.Idle)
    }
}