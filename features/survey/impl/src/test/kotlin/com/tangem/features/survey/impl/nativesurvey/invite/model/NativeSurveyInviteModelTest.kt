package com.tangem.features.survey.impl.nativesurvey.invite.model

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.common.routing.AppRoute
import com.tangem.core.analytics.api.AnalyticsEventHandler
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.decompose.navigation.Router
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.features.survey.NativeSurveyInvite
import com.tangem.features.survey.NativeSurveyInviteComponent
import com.tangem.features.survey.impl.nativesurvey.analytics.NativeSurveyAnalyticsEvent
import com.tangem.features.survey.impl.nativesurvey.analytics.NativeSurveyAnalyticsEvent.CloseMethod
import com.tangem.features.survey.impl.nativesurvey.invite.DefaultNativeSurveyInviteTrigger
import com.tangem.features.survey.impl.nativesurvey.model.SurveyEntry
import com.tangem.features.survey.impl.nativesurvey.model.SurveySource
import com.tangem.features.survey.impl.nativesurvey.opener.NativeSurveyOpener
import com.tangem.features.survey.impl.nativesurvey.repository.NativeSurveyRepository
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coJustRun
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class NativeSurveyInviteModelTest {

    private val router: Router = mockk()
    private val opener: NativeSurveyOpener = mockk()
    private val repository: NativeSurveyRepository = mockk()
    private val trigger: DefaultNativeSurveyInviteTrigger = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val analyticsEventHandler: AnalyticsEventHandler = mockk()
    private val userWallet: UserWallet.Cold = mockk()

    private val events = mutableListOf<AnalyticsEvent>()
    private val models = mutableListOf<NativeSurveyInviteModel>()
    private var dismissCount = 0

    @BeforeEach
    fun setUp() {
        clearMocks(router, opener, repository, trigger, getUserWalletUseCase, analyticsEventHandler, userWallet)
        events.clear()
        dismissCount = 0
        every { getUserWalletUseCase(USER_WALLET_ID) } returns userWallet.right()
        coJustRun { repository.refuseSheet(any()) }
        coJustRun { opener.open(any(), any()) }
        justRun { trigger.markShown() }
        justRun { analyticsEventHandler.send(capture(events)) }
    }

    @AfterEach
    fun tearDown() {
        models.forEach(NativeSurveyInviteModel::onDestroy)
        models.clear()
    }

    @Test
    fun `GIVEN the sheet WHEN shown twice THEN Entry Shown is sent and the card is hidden once`() = runTest {
        // Arrange
        val model = createModel()

        // Act
        repeat(2) { model.uiState.value.onShown() }

        // Assert
        assertThat(events).containsExactly(NativeSurveyAnalyticsEvent.EntryShown(INVITE, FLAG_KEY))
        verify(exactly = 1) { trigger.markShown() }
    }

    @ParameterizedTest
    @EnumSource(value = CloseMethod::class, names = ["CROSS", "SYSTEM_BACK", "SWIPE"])
    fun `GIVEN the sheet WHEN closed twice THEN it is refused and closed once with that method`(
        method: CloseMethod,
    ) = runTest {
        // Arrange
        val model = createModel()

        // Act
        repeat(2) { model.close(method) }
        advanceUntilIdle()

        // Assert
        assertThat(events).containsExactly(NativeSurveyAnalyticsEvent.EntryClosed(INVITE, FLAG_KEY, method))
        coVerify(exactly = 1) { repository.refuseSheet(sheetEntry()) }
        assertThat(dismissCount).isEqualTo(1)
    }

    @Test
    fun `GIVEN the sheet WHEN Share feedback is tapped twice THEN the survey opens once and the sheet closes`() =
        runTest {
            // Arrange
            val model = createModel()

            // Act
            repeat(2) { model.uiState.value.onShareClick() }
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 1) {
                opener.open(
                    NativeSurveyOpener.Request(
                        surveyId = SURVEY_ID,
                        source = AppRoute.NativeSurvey.Source.SHEET,
                        stage = STAGE,
                        repeatAfterDays = 180,
                        retryAfterCloseDays = 30,
                    ),
                    router,
                )
            }
            assertThat(dismissCount).isEqualTo(1)
            assertThat(events).isEmpty()
            coVerify(exactly = 0) { repository.refuseSheet(any()) }
        }

    @Test
    fun `GIVEN the survey loading WHEN the sheet is closed THEN it is refused and the opening is dropped`() = runTest {
        // Arrange
        val opened = CompletableDeferred<Unit>()
        coEvery { opener.open(any(), any()) } coAnswers { opened.await() }
        val model = createModel()
        model.uiState.value.onShareClick()
        advanceUntilIdle()

        // Act
        model.uiState.value.onCloseClick()
        model.onDestroy()
        opened.complete(Unit)
        advanceUntilIdle()

        // Assert
        assertThat(events).containsExactly(NativeSurveyAnalyticsEvent.EntryClosed(INVITE, FLAG_KEY, CloseMethod.CROSS))
        coVerify(exactly = 1) { repository.refuseSheet(sheetEntry()) }
        assertThat(dismissCount).isEqualTo(1)
    }

    @Test
    fun `GIVEN the wallet is gone WHEN the sheet is closed THEN it closes at once and nothing is refused`() = runTest {
        // Arrange
        every { getUserWalletUseCase(USER_WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        val model = createModel()

        // Act
        model.uiState.value.onCloseClick()
        val dismissedBeforeWrite = dismissCount
        advanceUntilIdle()

        // Assert
        assertThat(dismissedBeforeWrite).isEqualTo(1)
        assertThat(events).containsExactly(NativeSurveyAnalyticsEvent.EntryClosed(INVITE, FLAG_KEY, CloseMethod.CROSS))
        coVerify(exactly = 0) { repository.refuseSheet(any()) }
    }

    @Test
    fun `GIVEN the sheet replaced by another WHEN its collapse reports a dismissal THEN it is not a refusal`() =
        runTest {
            // Arrange
            val model = createModel()
            model.onDestroy()

            // Act
            model.uiState.value.onDismissRequest()
            advanceUntilIdle()

            // Assert
            assertThat(events).isEmpty()
            coVerify(exactly = 0) { repository.refuseSheet(any()) }
            assertThat(dismissCount).isEqualTo(0)
        }

    private fun NativeSurveyInviteModel.close(method: CloseMethod) {
        val state = uiState.value
        when (method) {
            CloseMethod.CROSS -> state.onCloseClick()
            CloseMethod.SYSTEM_BACK -> state.onBack()
            else -> state.onDismissRequest()
        }
    }

    private fun TestScope.createModel(): NativeSurveyInviteModel {
        val model = NativeSurveyInviteModel(
            dispatchers = createTestingCoroutineDispatcherProvider(),
            paramsContainer = MutableParamsContainer(
                NativeSurveyInviteComponent.Params(invite = INVITE, onDismiss = { dismissCount++ }),
            ),
            router = router,
            opener = opener,
            repository = repository,
            trigger = trigger,
            getUserWalletUseCase = getUserWalletUseCase,
            analyticsEventHandler = analyticsEventHandler,
            appCoroutineScope = TestAppCoroutineScope(this),
        )
        models += model
        return model
    }

    private fun sheetEntry() = SurveyEntry(
        surveyId = SURVEY_ID,
        source = SurveySource.SHEET,
        stage = STAGE,
        repeatAfterDays = 180,
        userWallet = userWallet,
        retryAfterCloseDays = 30,
    )

    private companion object {
        const val FLAG_KEY = "twi_1898_nps_survey"
        const val SURVEY_ID = 283996L
        const val STAGE = "funded_30d"
        val USER_WALLET_ID = UserWalletId("0A1B2C3D4E5F")
        val INVITE = NativeSurveyInvite(
            surveyId = SURVEY_ID,
            stage = STAGE,
            repeatAfterDays = 180,
            retryAfterCloseDays = 30,
            userWalletId = USER_WALLET_ID,
        )
    }
}