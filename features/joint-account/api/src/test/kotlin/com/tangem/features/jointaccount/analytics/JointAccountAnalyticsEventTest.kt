package com.tangem.features.jointaccount.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AppsFlyerIncludedEvent
import com.tangem.core.analytics.models.OtelMetric
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidResult
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.BlockaidSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.ErrorSource
import com.tangem.features.jointaccount.analytics.JointAccountAnalyticsEvent.JointAccountError
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class JointAccountAnalyticsEventTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a failure cause WHEN error event built THEN params match`(model: ErrorModel) {
        // Act
        val event = JointAccountError(source = ErrorSource.Sign, cause = model.cause)

        // Assert
        assertThat(event.params).isEqualTo(model.expectedParams)
    }

    @Test
    fun `GIVEN a counted signature WHEN Operation Signed built THEN params match the spec`() {
        // Act
        val event = JointAccountAnalyticsEvent.OperationSigned(
            signaturesCollected = 2,
            membersCount = 3,
            threshold = 2,
            isThresholdReached = true,
            blockchain = "Polygon",
            token = "POL",
        )

        // Assert
        assertThat(event.id).isEqualTo("[Joint Account] Operation Signed")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Signatures Collected" to "2",
                "Members Count" to "3",
                "Threshold" to "2",
                "Threshold Reached" to "Yes",
                "Blockchain" to "Polygon",
                "Token" to "POL",
            ),
        )
    }

    @Test
    fun `GIVEN a created account WHEN Joint Account Created built THEN it goes to AppsFlyer with the same params`() {
        // Act
        val event = JointAccountAnalyticsEvent.JointAccountCreated(membersCount = 3, threshold = 2)

        // Assert
        assertThat(event).isInstanceOf(AppsFlyerIncludedEvent::class.java)
        assertThat(event.appsFlyerReplacedEvent).isNull()
        assertThat(event.id).isEqualTo("[Joint Account] Joint Account Created")
        assertThat(event.params).isEqualTo(mapOf("Members Count" to "3", "Threshold" to "2"))
    }

    @ParameterizedTest
    @EnumSource(JointAccountAnalyticsEvent.SlotStatus::class)
    fun `GIVEN a slot status WHEN Invite Issued built THEN id and Slot Status match the spec`(
        status: JointAccountAnalyticsEvent.SlotStatus,
    ) {
        // Arrange
        val expected = when (status) {
            JointAccountAnalyticsEvent.SlotStatus.NotInvited -> "Not Invited"
            JointAccountAnalyticsEvent.SlotStatus.Invited -> "Invited"
            JointAccountAnalyticsEvent.SlotStatus.InviteExpired -> "Invite Expired"
        }

        // Act
        val event = JointAccountAnalyticsEvent.InviteIssued(slotStatus = status)

        // Assert
        assertThat(event.id).isEqualTo("[Joint Account] Invite Issued")
        assertThat(event.params).isEqualTo(mapOf("Slot Status" to expected))
    }

    @ParameterizedTest
    @EnumSource(ErrorSource::class)
    fun `GIVEN an error source WHEN error event built THEN Source matches the spec`(source: ErrorSource) {
        // Arrange
        val expected = when (source) {
            ErrorSource.Create -> "Create"
            ErrorSource.Join -> "Join"
            ErrorSource.CreateOperation -> "Create Operation"
            ErrorSource.Sign -> "Sign"
            ErrorSource.Decline -> "Decline"
            ErrorSource.Cancel -> "Cancel"
            ErrorSource.Confirm -> "Confirm"
            ErrorSource.Invite -> "Invite"
        }

        // Act
        val event = JointAccountError(source = source, errorMessage = "message")

        // Assert
        assertThat(event.params).isEqualTo(mapOf("Source" to expected, "Error Message" to "message"))
    }

    data class ErrorModel(val cause: Throwable, val expectedParams: Map<String, String>)

    private fun provideTestModels() = listOf(
        ErrorModel(
            cause = httpError(errorBody = """{"code":"NONCE_MISMATCH"}"""),
            expectedParams = params(errorCode = "NONCE_MISMATCH"),
        ),
        ErrorModel(
            cause = httpError(errorBody = """{"message":"no code here"}"""),
            expectedParams = params(errorCode = "400"),
        ),
        ErrorModel(
            cause = httpError(errorBody = "not a json"),
            expectedParams = params(errorCode = "400"),
        ),
        ErrorModel(
            cause = httpError(errorBody = null),
            expectedParams = params(errorCode = "400"),
        ),
        ErrorModel(
            cause = IllegalStateException(HTTP_MESSAGE),
            expectedParams = params(errorCode = null),
        ),
    )

    private fun httpError(errorBody: String?) = ApiResponseError.HttpException(
        code = ApiResponseError.HttpException.Code.BAD_REQUEST,
        message = HTTP_MESSAGE,
        errorBody = errorBody,
    )

    private fun params(errorCode: String?): Map<String, String> = buildMap {
        put("Source", "Sign")
        errorCode?.let { put("Error Code", it) }
        put("Error Message", HTTP_MESSAGE)
    }

    private companion object {
        const val HTTP_MESSAGE = "Bad request"
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class ConfirmAddress {

        @Test
        fun `GIVEN account size WHEN Confirm Address Screen Opened built THEN id and params match the spec`() {
            // Act
            val event = JointAccountAnalyticsEvent.ConfirmAddressScreenOpened(membersCount = 3, threshold = 2)

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Confirm Address Screen Opened")
            assertThat(event.params).isEqualTo(mapOf("Members Count" to "3", "Threshold" to "2"))
        }

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN activation flag WHEN Account Confirmed built THEN id and params match the spec`(
            model: ConfirmedModel,
        ) {
            // Act
            val event = JointAccountAnalyticsEvent.AccountConfirmed(
                membersCount = 3,
                threshold = 2,
                isAccountActivated = model.isAccountActivated,
            )

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Account Confirmed")
            assertThat(event.params).isEqualTo(
                mapOf("Members Count" to "3", "Threshold" to "2", "Account Activated" to model.expected),
            )
        }

        @Test
        fun `GIVEN account size WHEN Button Address Doesn't Match built THEN id and params match the spec`() {
            // Act
            val event = JointAccountAnalyticsEvent.ButtonAddressDoesntMatch(membersCount = 3, threshold = 2)

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Button - Address Doesn't Match")
            assertThat(event.params).isEqualTo(mapOf("Members Count" to "3", "Threshold" to "2"))
        }

        @Test
        fun `GIVEN Button Address Doesn't Match WHEN mirrored to monitoring THEN it is a counter without attributes`() {
            // Act
            val event = JointAccountAnalyticsEvent.ButtonAddressDoesntMatch(membersCount = 3, threshold = 2)

            // Assert
            assertThat(event.otelMetric).isEqualTo(OtelMetric.Counter(allowedParams = emptySet()))
        }

        @Test
        fun `GIVEN Account Confirmed WHEN mirrored to monitoring THEN it is a counter without attributes`() {
            // Act
            val event = JointAccountAnalyticsEvent.AccountConfirmed(
                membersCount = 3,
                threshold = 2,
                isAccountActivated = true,
            )

            // Assert
            assertThat(event.otelMetric).isEqualTo(OtelMetric.Counter(allowedParams = emptySet()))
        }

        private fun provideTestModels() = listOf(
            ConfirmedModel(isAccountActivated = true, expected = "Yes"),
            ConfirmedModel(isAccountActivated = false, expected = "No"),
        )
    }

    data class ConfirmedModel(val isAccountActivated: Boolean, val expected: String)

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Blockaid {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a source and a result WHEN Blockaid Check built THEN id and params match the spec`(
            model: CheckModel,
        ) {
            // Act
            val event = JointAccountAnalyticsEvent.BlockaidCheck(
                source = model.source,
                result = model.result,
                blockchain = "Polygon",
            )

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Blockaid Check")
            assertThat(event.params).isEqualTo(
                mapOf("Source" to model.expectedSource, "Result" to model.expectedResult, "Blockchain" to "Polygon"),
            )
        }

        @ParameterizedTest
        @EnumSource(BlockaidSource::class)
        fun `GIVEN a source WHEN Notice Risky Address built THEN id and params match the spec`(source: BlockaidSource) {
            // Act
            val event = JointAccountAnalyticsEvent.NoticeRiskyAddress(source = source, blockchain = "Ethereum")

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Notice - Risky Address")
            assertThat(event.params).isEqualTo(mapOf("Source" to source.specValue(), "Blockchain" to "Ethereum"))
        }

        @ParameterizedTest
        @EnumSource(BlockaidSource::class)
        fun `GIVEN a source WHEN Button Sign Anyway built THEN id and params match the spec`(source: BlockaidSource) {
            // Act
            val event = JointAccountAnalyticsEvent.ButtonSignAnyway(source = source, blockchain = "Ethereum")

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Button - Sign Anyway")
            assertThat(event.params).isEqualTo(mapOf("Source" to source.specValue(), "Blockchain" to "Ethereum"))
        }

        @ParameterizedTest
        @EnumSource(BlockaidSource::class)
        fun `GIVEN a source WHEN Notice Malicious Transaction built THEN id and params match the spec`(
            source: BlockaidSource,
        ) {
            // Act
            val event = JointAccountAnalyticsEvent.NoticeMaliciousTransaction(source = source, blockchain = "Ethereum")

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Notice - Malicious Transaction")
            assertThat(event.params).isEqualTo(mapOf("Source" to source.specValue(), "Blockchain" to "Ethereum"))
        }

        private fun BlockaidSource.specValue(): String = when (this) {
            BlockaidSource.CreateOperation -> "Create Operation"
            BlockaidSource.Sign -> "Sign"
        }

        private fun provideTestModels() = listOf(
            CheckModel(BlockaidSource.CreateOperation, BlockaidResult.Benign, "Create Operation", "Benign"),
            CheckModel(BlockaidSource.Sign, BlockaidResult.Warning, "Sign", "Warning"),
            CheckModel(BlockaidSource.Sign, BlockaidResult.Malicious, "Sign", "Malicious"),
            CheckModel(BlockaidSource.CreateOperation, BlockaidResult.Error, "Create Operation", "Error"),
            CheckModel(BlockaidSource.Sign, BlockaidResult.Timeout, "Sign", "Timeout"),
            CheckModel(
                source = BlockaidSource.CreateOperation,
                result = BlockaidResult.UnsupportedNetwork,
                expectedSource = "Create Operation",
                expectedResult = "Unsupported Network",
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class CreationSource {

        @ParameterizedTest
        @EnumSource(JointAccountFeatureEntry.JointAccountCreation.Source::class)
        fun `GIVEN a source WHEN Intro Screen Opened built THEN id and params match the spec`(
            source: JointAccountFeatureEntry.JointAccountCreation.Source,
        ) {
            // Act
            val event = JointAccountAnalyticsEvent.IntroScreenOpened(source = source)

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Intro Screen Opened")
            assertThat(event.params).isEqualTo(mapOf("Source" to source.specValue()))
        }

        @ParameterizedTest
        @EnumSource(JointAccountFeatureEntry.JointAccountCreation.Source::class)
        fun `GIVEN a source WHEN Button Create Joint Account built THEN id and params match the spec`(
            source: JointAccountFeatureEntry.JointAccountCreation.Source,
        ) {
            // Act
            val event = JointAccountAnalyticsEvent.ButtonCreateJointAccount(source = source)

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Button - Create Joint Account")
            assertThat(event.params).isEqualTo(mapOf("Source" to source.specValue()))
        }

        @Test
        fun `GIVEN short flow WHEN Short Flow Screen Opened built THEN id matches the spec AND no params`() {
            // Act
            val event = JointAccountAnalyticsEvent.ShortFlowScreenOpened()

            // Assert
            assertThat(event.id).isEqualTo("[Joint Account] Short Flow Screen Opened")
            assertThat(event.params).isEmpty()
        }

        private fun JointAccountFeatureEntry.JointAccountCreation.Source.specValue(): String = when (this) {
            JointAccountFeatureEntry.JointAccountCreation.Source.AddAccount -> "Settings"
            JointAccountFeatureEntry.JointAccountCreation.Source.MainScreen -> "Markets"
            JointAccountFeatureEntry.JointAccountCreation.Source.AllServices -> "All Services"
            JointAccountFeatureEntry.JointAccountCreation.Source.Deeplink -> "Deeplink"
        }
    }

    data class CheckModel(
        val source: BlockaidSource,
        val result: BlockaidResult,
        val expectedSource: String,
        val expectedResult: String,
    )
}