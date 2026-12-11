package com.tangem.features.jointaccount.analytics

import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.core.analytics.models.AppsFlyerIncludedEvent
import com.tangem.core.analytics.models.OtelIncludedEvent
import com.tangem.core.analytics.models.OtelMetric
import com.tangem.core.remote.response.ApiResponseError
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

sealed class JointAccountAnalyticsEvent(
    event: String,
    params: Map<String, String> = emptyMap(),
) : AnalyticsEvent(category = CATEGORY, event = event, params = params) {

    class ButtonCreateJointAccount(
        source: JointAccountFeatureEntry.JointAccountCreation.Source,
    ) : JointAccountAnalyticsEvent(
        event = "Button - Create Joint Account",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    class IntroScreenOpened(source: JointAccountFeatureEntry.JointAccountCreation.Source) : JointAccountAnalyticsEvent(
        event = "Intro Screen Opened",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    class ShortFlowScreenOpened : JointAccountAnalyticsEvent(event = "Short Flow Screen Opened")

    class JointAccountCreated(membersCount: Int, threshold: Int) : JointAccountAnalyticsEvent(
        event = "Joint Account Created",
        params = mapOf(
            MEMBERS_COUNT to membersCount.toString(),
            THRESHOLD to threshold.toString(),
        ),
    ), AppsFlyerIncludedEvent

    class InviteLinkOpened : JointAccountAnalyticsEvent(event = "Invite Link Opened")

    class AccountJoined(membersCount: Int, threshold: Int) : JointAccountAnalyticsEvent(
        event = "Account Joined",
        params = mapOf(
            MEMBERS_COUNT to membersCount.toString(),
            THRESHOLD to threshold.toString(),
        ),
    )

    /** [slotStatus] is the slot's status before the invite was issued */
    class InviteIssued(slotStatus: SlotStatus) : JointAccountAnalyticsEvent(
        event = "Invite Issued",
        params = mapOf(SLOT_STATUS to slotStatus.value),
    )

    @Suppress("LongParameterList")
    class OperationSigned(
        signaturesCollected: Int,
        membersCount: Int,
        threshold: Int,
        isThresholdReached: Boolean,
        blockchain: String,
        token: String,
    ) : JointAccountAnalyticsEvent(
        event = "Operation Signed",
        params = mapOf(
            SIGNATURES_COLLECTED to signaturesCollected.toString(),
            MEMBERS_COUNT to membersCount.toString(),
            THRESHOLD to threshold.toString(),
            THRESHOLD_REACHED to if (isThresholdReached) "Yes" else "No",
            AnalyticsParam.BLOCKCHAIN to blockchain,
            AnalyticsParam.TOKEN_PARAM to token,
        ),
    )

    class ConfirmAddressScreenOpened(membersCount: Int, threshold: Int) : JointAccountAnalyticsEvent(
        event = "Confirm Address Screen Opened",
        params = mapOf(
            MEMBERS_COUNT to membersCount.toString(),
            THRESHOLD to threshold.toString(),
        ),
    )

    /**
     * [isAccountActivated] tells whether this confirmation was the last one the account was waiting for.
     * Mirrored to monitoring as the base for the share of members reporting a mismatched address
     */
    class AccountConfirmed(membersCount: Int, threshold: Int, isAccountActivated: Boolean) :
        JointAccountAnalyticsEvent(
            event = "Account Confirmed",
            params = mapOf(
                MEMBERS_COUNT to membersCount.toString(),
                THRESHOLD to threshold.toString(),
                ACCOUNT_ACTIVATED to if (isAccountActivated) "Yes" else "No",
            ),
        ),
        OtelIncludedEvent {
        override val otelMetric = OtelMetric.Counter()
    }

    /** Mirrored to monitoring: every click is a member reporting an address that differs from the one they were told */
    class ButtonAddressDoesntMatch(membersCount: Int, threshold: Int) :
        JointAccountAnalyticsEvent(
            event = "Button - Address Doesn't Match",
            params = mapOf(
                MEMBERS_COUNT to membersCount.toString(),
                THRESHOLD to threshold.toString(),
            ),
        ),
        OtelIncludedEvent {

        override val otelMetric = OtelMetric.Counter()
    }

    class NoticeAccountsLimitReached(source: LimitSource) : JointAccountAnalyticsEvent(
        event = "Notice - Accounts Limit Reached",
        params = mapOf(AnalyticsParam.SOURCE to source.value),
    )

    /**
     * An error the user was shown. [errorCode] is the backend's own `code` from the error body when there is one,
     * else the HTTP status; absent for a failure that never reached the backend.
     */
    class JointAccountError private constructor(
        source: ErrorSource,
        errorCode: String?,
        errorMessage: String,
    ) : JointAccountAnalyticsEvent(
        event = "Joint Account Error",
        params = buildMap {
            put(AnalyticsParam.SOURCE, source.value)
            errorCode?.let { put(AnalyticsParam.ERROR_CODE, it) }
            put(ERROR_MESSAGE, errorMessage)
        },
    ) {

        constructor(source: ErrorSource, cause: Throwable) : this(
            source = source,
            errorCode = (cause as? ApiResponseError.HttpException)?.errorCode(),
            errorMessage = cause.message ?: cause::class.java.simpleName,
        )

        /** A failure detected in the app, with no backend response behind it */
        constructor(source: ErrorSource, errorMessage: String) : this(
            source = source,
            errorCode = null,
            errorMessage = errorMessage,
        )
    }

    class BlockaidCheck(
        source: BlockaidSource,
        result: BlockaidResult,
        blockchain: String,
    ) : JointAccountAnalyticsEvent(
        event = "Blockaid Check",
        params = mapOf(
            AnalyticsParam.SOURCE to source.value,
            RESULT to result.value,
            AnalyticsParam.BLOCKCHAIN to blockchain,
        ),
    )

    class NoticeRiskyAddress(source: BlockaidSource, blockchain: String) : JointAccountAnalyticsEvent(
        event = "Notice - Risky Address",
        params = mapOf(AnalyticsParam.SOURCE to source.value, AnalyticsParam.BLOCKCHAIN to blockchain),
    )

    class ButtonSignAnyway(source: BlockaidSource, blockchain: String) : JointAccountAnalyticsEvent(
        event = "Button - Sign Anyway",
        params = mapOf(AnalyticsParam.SOURCE to source.value, AnalyticsParam.BLOCKCHAIN to blockchain),
    )

    class NoticeMaliciousTransaction(source: BlockaidSource, blockchain: String) : JointAccountAnalyticsEvent(
        event = "Notice - Malicious Transaction",
        params = mapOf(AnalyticsParam.SOURCE to source.value, AnalyticsParam.BLOCKCHAIN to blockchain),
    )

    enum class BlockaidSource(val value: String) {
        CreateOperation("Create Operation"),
        Sign("Sign"),
    }

    enum class BlockaidResult(val value: String) {
        Benign("Benign"),
        Warning("Warning"),
        Malicious("Malicious"),
        Error("Error"),
        Timeout("Timeout"),
        UnsupportedNetwork("Unsupported Network"),
    }

    enum class SlotStatus(val value: String) {
        NotInvited("Not Invited"),
        Invited("Invited"),
        InviteExpired("Invite Expired"),
    }

    enum class LimitSource(val value: String) {
        Create("Create"),
        Join("Join"),
    }

    enum class ErrorSource(val value: String) {
        Create("Create"),
        Join("Join"),
        CreateOperation("Create Operation"),
        Sign("Sign"),
        Decline("Decline"),
        Cancel("Cancel"),
        Confirm("Confirm"),
        Invite("Invite"),
    }

    private companion object {
        const val CATEGORY = "Joint Account"
        const val MEMBERS_COUNT = "Members Count"
        const val THRESHOLD = "Threshold"
        const val ACCOUNT_ACTIVATED = "Account Activated"
        const val SIGNATURES_COLLECTED = "Signatures Collected"
        const val THRESHOLD_REACHED = "Threshold Reached"
        const val RESULT = "Result"
        const val SLOT_STATUS = "Slot Status"
    }
}

/** Names the place the flow was started from, with the values of `[Settings / Wallet Settings] Button - Add Account` */
private val JointAccountFeatureEntry.JointAccountCreation.Source.value: String
    get() = when (this) {
        JointAccountFeatureEntry.JointAccountCreation.Source.AddAccount -> AnalyticsParam.ScreensSources.Settings.value
        JointAccountFeatureEntry.JointAccountCreation.Source.MainScreen -> AnalyticsParam.ScreensSources.Markets.value
        JointAccountFeatureEntry.JointAccountCreation.Source.AllServices -> "All Services"
        JointAccountFeatureEntry.JointAccountCreation.Source.Deeplink -> AnalyticsParam.ScreensSources.Deeplink.value
    }

private fun ApiResponseError.HttpException.errorCode(): String = bodyCode() ?: code.numericCode.toString()

private fun ApiResponseError.HttpException.bodyCode(): String? = errorBody?.let { body ->
    runCatching { Json.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.contentOrNull }.getOrNull()
}

private const val ERROR_MESSAGE = "Error Message"