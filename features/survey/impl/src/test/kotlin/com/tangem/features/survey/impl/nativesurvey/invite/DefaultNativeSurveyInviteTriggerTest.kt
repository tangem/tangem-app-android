package com.tangem.features.survey.impl.nativesurvey.invite

import com.google.common.truth.Truth.assertThat
import com.tangem.core.abtests.manager.ABTestsManager
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.models.wallet.hashedStringValue
import com.tangem.features.survey.NativeSurveyInvite
import com.tangem.features.survey.SurveyFeatureToggles
import com.tangem.features.survey.impl.nativesurvey.repository.NativeSurveyRepository
import com.tangem.test.core.ProvideTestModels
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class DefaultNativeSurveyInviteTriggerTest {

    private val surveyFeatureToggles: SurveyFeatureToggles = mockk()
    private val repository: NativeSurveyRepository = mockk()
    private val abTestsManager: ABTestsManager = mockk()
    private val userWallet: UserWallet.Cold = mockk()

    @BeforeEach
    fun setUp() {
        clearMocks(surveyFeatureToggles, repository, abTestsManager, userWallet)
        every { userWallet.isLocked } returns false
        every { userWallet.walletId } returns WALLET_ID
        every { surveyFeatureToggles.isNpsSurveyEnabled } returns true
        every { repository.isAvailable } returns true
        coEvery { repository.isSheetClosed(any()) } returns false
        every { abTestsManager.hasFetchedVariants(WALLET_ID.hashedStringValue) } returns true
        every { abTestsManager.peekValue(FLAG_KEY) } returns "funded_30d"
        every { abTestsManager.peekPayload(FLAG_KEY) } returns PAYLOAD
        coEvery { abTestsManager.getValue(FLAG_KEY, any()) } returns "funded_30d"
    }

    @Test
    fun `GIVEN an assigned variant and a free slot WHEN checked THEN the invitation is found and exposed`() =
        runTest {
            // Act
            val actual = createTrigger().findInvite(userWallet, isSlotTaken = { false })

            // Assert
            assertThat(actual).isEqualTo(invite())
            coVerify(exactly = 1) { abTestsManager.getValue(FLAG_KEY, any()) }
            coVerify(exactly = 1) { repository.isSheetClosed(SURVEY_ID) }
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class EarlyExit {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed check before the experiment WHEN checked THEN nothing is found and nothing is exposed`(
            model: EarlyExitModel,
        ) = runTest {
            // Arrange
            every { surveyFeatureToggles.isNpsSurveyEnabled } returns model.isEnabled
            every { repository.isAvailable } returns model.hasToken
            every { userWallet.isLocked } returns model.isLocked
            every { abTestsManager.hasFetchedVariants(WALLET_ID.hashedStringValue) } returns model.isFetched
            every { abTestsManager.peekValue(FLAG_KEY) } returns model.variant

            // Act
            val actual = createTrigger().findInvite(userWallet, isSlotTaken = { model.isSlotTaken })

            // Assert
            assertThat(actual).isNull()
            verify(exactly = model.variantReads) { abTestsManager.peekValue(any()) }
            coVerify(exactly = 0) { abTestsManager.getValue(any(), any()) }
        }

        private fun provideTestModels() = listOf(
            EarlyExitModel(case = "toggle off", isEnabled = false),
            EarlyExitModel(case = "no token", hasToken = false),
            EarlyExitModel(case = "slot taken", isSlotTaken = true),
            EarlyExitModel(case = "locked wallet", isLocked = true),
            EarlyExitModel(case = "variants not fetched for the wallet", isFetched = false),
            EarlyExitModel(case = "no variant", variant = null, variantReads = 1),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class RepeatedCheck {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a failed check of this launch WHEN checked again THEN nothing is found`(model: FirstCheckModel) =
            runTest {
                // Arrange
                val trigger = createTrigger()
                every { abTestsManager.hasFetchedVariants(WALLET_ID.hashedStringValue) } returns model.isFetched
                trigger.findInvite(userWallet, isSlotTaken = { model.isSlotTaken })
                every { abTestsManager.hasFetchedVariants(WALLET_ID.hashedStringValue) } returns true

                // Act
                val actual = trigger.findInvite(userWallet, isSlotTaken = { false })

                // Assert
                assertThat(actual).isNull()
                verify(exactly = 0) { abTestsManager.peekValue(any()) }
            }

        private fun provideTestModels() = listOf(
            FirstCheckModel(case = "slot taken", isSlotTaken = true),
            FirstCheckModel(case = "variants not fetched", isFetched = false),
        )
    }

    @Test
    fun `GIVEN the sheet closed by its term WHEN checked THEN nothing is found after the exposure`() = runTest {
        // Arrange
        coEvery { repository.isSheetClosed(any()) } returns true

        // Act
        val actual = createTrigger().findInvite(userWallet, isSlotTaken = { false })

        // Assert
        assertThat(actual).isNull()
        coVerify(exactly = 1) { abTestsManager.getValue(FLAG_KEY, any()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Payload {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a variant payload WHEN checked THEN only a valid survey id makes an invitation`(
            model: PayloadModel,
        ) = runTest {
            // Arrange
            every { abTestsManager.peekPayload(FLAG_KEY) } returns model.payload

            // Act
            val actual = createTrigger().findInvite(userWallet, isSlotTaken = { false })

            // Assert
            assertThat(actual).isEqualTo(model.expected)
            coVerify(exactly = if (model.expected == null) 0 else 1) { abTestsManager.getValue(FLAG_KEY, any()) }
        }

        private fun provideTestModels() = listOf(
            PayloadModel(
                case = "numbers as digit strings",
                payload = """{"survey_id":"283996","repeat_after_days":"180","retry_after_close_days":"0"}""",
                expected = invite(stage = "", retryAfterCloseDays = 0),
            ),
            PayloadModel(
                case = "survey id only",
                payload = """{"survey_id":283996}""",
                expected = invite(stage = "", repeatAfterDays = null, retryAfterCloseDays = null),
            ),
            PayloadModel(
                case = "malformed terms",
                payload = """{"survey_id":283996,"stage":7,"repeat_after_days":-1,"retry_after_close_days":1.5}""",
                expected = invite(stage = "", repeatAfterDays = null, retryAfterCloseDays = null),
            ),
            PayloadModel(case = "no payload", payload = null, expected = null),
            PayloadModel(case = "not an object", payload = "funded_30d", expected = null),
            PayloadModel(case = "no survey id", payload = """{"stage":"funded_30d"}""", expected = null),
            PayloadModel(case = "zero survey id", payload = """{"survey_id":0}""", expected = null),
            PayloadModel(case = "negative survey id", payload = """{"survey_id":-5}""", expected = null),
            PayloadModel(case = "fractional survey id", payload = """{"survey_id":2.5}""", expected = null),
            PayloadModel(case = "survey id not a number", payload = """{"survey_id":"abc"}""", expected = null),
        )
    }

    @Test
    fun `GIVEN a new launch WHEN the invitation is shown THEN it is marked shown only from then on`() {
        // Arrange
        val trigger = createTrigger()
        val beforeShown = trigger.isInviteShown.value

        // Act
        trigger.markShown()

        // Assert
        assertThat(listOf(beforeShown, trigger.isInviteShown.value)).containsExactly(false, true).inOrder()
    }

    private fun createTrigger() = DefaultNativeSurveyInviteTrigger(
        surveyFeatureToggles = surveyFeatureToggles,
        repository = repository,
        abTestsManager = abTestsManager,
    )

    private fun invite(
        stage: String = "funded_30d",
        repeatAfterDays: Int? = 180,
        retryAfterCloseDays: Int? = 30,
    ) = NativeSurveyInvite(
        surveyId = SURVEY_ID,
        stage = stage,
        repeatAfterDays = repeatAfterDays,
        retryAfterCloseDays = retryAfterCloseDays,
    )

    data class EarlyExitModel(
        val case: String,
        val isEnabled: Boolean = true,
        val hasToken: Boolean = true,
        val isSlotTaken: Boolean = false,
        val isLocked: Boolean = false,
        val isFetched: Boolean = true,
        val variant: String? = "funded_30d",
        val variantReads: Int = 0,
    ) {
        override fun toString() = case
    }

    data class FirstCheckModel(val case: String, val isSlotTaken: Boolean = false, val isFetched: Boolean = true) {
        override fun toString() = case
    }

    data class PayloadModel(val case: String, val payload: String?, val expected: NativeSurveyInvite?) {
        override fun toString() = case
    }

    private companion object {
        const val FLAG_KEY = "twi_1898_nps_survey"
        const val SURVEY_ID = 283996L
        val WALLET_ID = UserWalletId("011")
        const val PAYLOAD =
            """{"survey_id":283996,"stage":"funded_30d","repeat_after_days":180,"retry_after_close_days":30}"""
    }
}