package com.tangem.tap.common.pushes

import android.os.Bundle
import com.tangem.core.navigation.deeplink.DeepLinkBuilder
import com.tangem.common.routing.deeplink.DeeplinkConst.ACCOUNT_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.CUSTOMER_WALLET_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.DEEPLINK_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.DERIVATION_PATH_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.ENTRY_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.NAME_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.NETWORK_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.TOKEN_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.TRANSACTION_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.TYPE_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.WALLET_ID_KEY
import com.tangem.common.routing.deeplink.DeeplinkConst.WEBLINK_KEY
import com.tangem.core.navigation.deeplink.DeepLinkHandler
import com.tangem.domain.notifications.models.NotificationType
import com.tangem.domain.tangempay.model.TangemPayPushNotificationType
import com.tangem.features.jointaccount.deeplink.JointAccountDeepLinkHandler
import com.tangem.features.tangempay.deeplink.TangemPayMainDeepLinkHandler
import com.tangem.features.tokendetails.deeplink.TokenDetailsDeepLinkHandler
import com.tangem.utils.converter.Converter

/**
 * Converts a push payload to a deeplink, in this precedence order:
 * 1. [DEEPLINK_KEY] — a ready-made deeplink, passed through verbatim.
 * 2. Tangem Pay flat keys ([CUSTOMER_WALLET_ID_KEY] + a known [TangemPayPushNotificationType]).
 * 3. Joint account flat keys ([TYPE_KEY] ∈ [jointAccountTypes] + [WALLET_ID_KEY] + [ACCOUNT_ID_KEY]).
 * 4. Token flat keys ([TYPE_KEY] + [NETWORK_ID_KEY] + [TOKEN_ID_KEY] + [WALLET_ID_KEY]).
 * 5. [WEBLINK_KEY] — the destination of a marketing / Customer.io push (`link` is also Customer.io's own
 *    deeplink key). It is deliberately last, so it can never preempt a backend-generated transactional push.
 *
 * The result is not validated here — the caller checks [DeepLinkHandler.isOpenableFromPush] and decides how to
 * dispatch it. A value that no handler routes falls back to a browser only for trusted web hosts, which is why an
 * arbitrary [WEBLINK_KEY] value may be returned from here.
 */
object PayloadToDeeplinkConverter : Converter<Map<String, String>, String?> {

    private const val SCHEME_SEPARATOR = "://"

    private val jointAccountTypes = setOf(
        NotificationType.JointMembers.type,
        NotificationType.JointOverview.type,
        NotificationType.JointTokens.type,
    )

    override fun convert(value: Map<String, String>): String? {
        return when {
            value[DEEPLINK_KEY] != null -> value[DEEPLINK_KEY]
            isTangemPayPushNotificationPayload(value) -> buildTangemPayNotificationDeeplink(value)
            isJointAccountPushNotificationPayload(value) -> buildJointAccountNotificationDeeplink(value)
            isTangemPushNotificationPayload(value) -> buildNotificationDeeplink(value)
            else -> value[WEBLINK_KEY]
        }
    }

    fun convertBundle(bundle: Bundle?): String? {
        if (bundle == null) return null
        return convert(bundleToPayload(bundle))
    }

    fun bundleToPayload(bundle: Bundle?): Map<String, String> {
        if (bundle == null) return emptyMap()
        val bundleDataMap = mutableMapOf<String, String>()
        for (key in bundle.keySet()) {
            val value = bundle.getString(key)
            if (value != null) {
                bundleDataMap[key] = value
            }
        }
        return bundleDataMap
    }

    fun isOpenReportedByTangemPayHandler(payload: Map<String, String>): Boolean {
        val type = payload[TYPE_KEY]?.let(TangemPayPushNotificationType::fromValue)
        return type == TangemPayPushNotificationType.KYC_ADDITIONAL_INFO && isConvertedToTangemPayDeeplink(payload)
    }

    @Suppress("ReturnCount")
    private fun buildNotificationDeeplink(payload: Map<String, String>): String? {
        val type = payload[TYPE_KEY] ?: return null
        val networkId = payload[NETWORK_ID_KEY] ?: return null
        val tokenId = payload[TOKEN_ID_KEY] ?: return null
        val walletId = payload[WALLET_ID_KEY] ?: return null
        val derivationPath = payload[DERIVATION_PATH_KEY].orEmpty()
        val transactionId = payload[TRANSACTION_ID_KEY]
        val name = payload[NAME_KEY]
        val accountId = payload[ACCOUNT_ID_KEY]?.takeIf(String::isNotBlank)

        return deepLinkBuilder(key = TokenDetailsDeepLinkHandler.DEEPLINK_KEY).apply {
            addQueryParam(NETWORK_ID_KEY, networkId)
            addQueryParam(TOKEN_ID_KEY, tokenId)
            addQueryParam(TYPE_KEY, type)
            addQueryParam(WALLET_ID_KEY, walletId)
            if (derivationPath.isNotBlank()) {
                addQueryParam(DERIVATION_PATH_KEY, derivationPath)
            }

            if (transactionId != null) {
                addQueryParam(TRANSACTION_ID_KEY, transactionId)
            }
            if (name != null) {
                addQueryParam(NAME_KEY, name)
            }
            if (accountId != null) {
                addQueryParam(ACCOUNT_ID_KEY, accountId)
            }
        }.build()
    }

    private fun isTangemPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload.containsKey(TYPE_KEY) &&
            payload.containsKey(NETWORK_ID_KEY) &&
            payload.containsKey(TOKEN_ID_KEY) &&
            payload.containsKey(WALLET_ID_KEY)
    }

    private fun isJointAccountPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload[TYPE_KEY] in jointAccountTypes &&
            !payload[WALLET_ID_KEY].isNullOrBlank() &&
            !payload[ACCOUNT_ID_KEY].isNullOrBlank()
    }

    private fun buildJointAccountNotificationDeeplink(payload: Map<String, String>): String? {
        val type = payload[TYPE_KEY] ?: return null
        val walletId = payload[WALLET_ID_KEY]?.takeIf(String::isNotBlank) ?: return null
        val accountId = payload[ACCOUNT_ID_KEY]?.takeIf(String::isNotBlank) ?: return null
        val entry = when (type) {
            NotificationType.JointMembers.type -> JointAccountDeepLinkHandler.ENTRY_MEMBERS
            NotificationType.JointOverview.type -> JointAccountDeepLinkHandler.ENTRY_OVERVIEW
            NotificationType.JointTokens.type -> null
            else -> return null
        }

        return deepLinkBuilder(key = JointAccountDeepLinkHandler.DEEPLINK_KEY).apply {
            if (entry != null) {
                addQueryParam(ENTRY_KEY, entry)
            }
            addQueryParam(WALLET_ID_KEY, walletId)
            addQueryParam(ACCOUNT_ID_KEY, accountId)
            addQueryParam(TYPE_KEY, type)
        }.build()
    }

    private fun isTangemPayPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload.containsKey(CUSTOMER_WALLET_ID_KEY) &&
            payload[TYPE_KEY]?.let(TangemPayPushNotificationType::fromValue) != null
    }

    private fun isConvertedToTangemPayDeeplink(payload: Map<String, String>): Boolean {
        val tangemPayDeeplink = buildTangemPayNotificationDeeplink(payload) ?: return false
        return convert(payload) == tangemPayDeeplink
    }

    private fun buildTangemPayNotificationDeeplink(payload: Map<String, String>): String? {
        val walletId = payload[CUSTOMER_WALLET_ID_KEY]
        val type = payload[TYPE_KEY]
        if (walletId.isNullOrEmpty() || type.isNullOrEmpty()) return null

        return deepLinkBuilder(key = TangemPayMainDeepLinkHandler.TANGEM_DEEPLINK_KEY).apply {
            payload.forEach { (key, value) -> addQueryParam(key, value) }
        }.build()
    }

    /** Starts a deep link of a handler [key] in the `scheme://host` form. */
    private fun deepLinkBuilder(key: String): DeepLinkBuilder = DeepLinkBuilder()
        .setScheme(key.substringBefore(SCHEME_SEPARATOR))
        .setAction(key.substringAfter(SCHEME_SEPARATOR))
}