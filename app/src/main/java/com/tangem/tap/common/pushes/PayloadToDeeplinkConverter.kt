package com.tangem.tap.common.pushes

import android.os.Bundle
import com.tangem.core.navigation.deeplink.DeepLinkBuilder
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
 * 2. Tangem Pay flat keys ([TangemPayMainDeepLinkHandler.CUSTOMER_WALLET_ID_KEY] + a known
 *    [TangemPayPushNotificationType]).
 * 3. Joint account flat keys (type ∈ [jointAccountTypes] + wallet id + account id, see [JointAccountDeepLinkHandler]).
 * 4. Token flat keys (type + network id + token id + wallet id, see [TokenDetailsDeepLinkHandler]).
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
        val type = payload[TangemPayMainDeepLinkHandler.TYPE_KEY]?.let(TangemPayPushNotificationType::fromValue)
        return type == TangemPayPushNotificationType.KYC_ADDITIONAL_INFO && isConvertedToTangemPayDeeplink(payload)
    }

    @Suppress("ReturnCount")
    private fun buildNotificationDeeplink(payload: Map<String, String>): String? {
        val type = payload[TokenDetailsDeepLinkHandler.TYPE_KEY] ?: return null
        val networkId = payload[TokenDetailsDeepLinkHandler.NETWORK_ID_KEY] ?: return null
        val tokenId = payload[TokenDetailsDeepLinkHandler.TOKEN_ID_KEY] ?: return null
        val walletId = payload[TokenDetailsDeepLinkHandler.WALLET_ID_KEY] ?: return null
        val derivationPath = payload[TokenDetailsDeepLinkHandler.DERIVATION_PATH_KEY].orEmpty()
        val transactionId = payload[TokenDetailsDeepLinkHandler.TRANSACTION_ID_KEY]
        val name = payload[NAME_KEY]
        val accountId = payload[TokenDetailsDeepLinkHandler.ACCOUNT_ID_KEY]?.takeIf(String::isNotBlank)

        return deepLinkBuilder(key = TokenDetailsDeepLinkHandler.DEEPLINK_KEY).apply {
            addQueryParam(TokenDetailsDeepLinkHandler.NETWORK_ID_KEY, networkId)
            addQueryParam(TokenDetailsDeepLinkHandler.TOKEN_ID_KEY, tokenId)
            addQueryParam(TokenDetailsDeepLinkHandler.TYPE_KEY, type)
            addQueryParam(TokenDetailsDeepLinkHandler.WALLET_ID_KEY, walletId)
            if (derivationPath.isNotBlank()) {
                addQueryParam(TokenDetailsDeepLinkHandler.DERIVATION_PATH_KEY, derivationPath)
            }

            if (transactionId != null) {
                addQueryParam(TokenDetailsDeepLinkHandler.TRANSACTION_ID_KEY, transactionId)
            }
            if (name != null) {
                addQueryParam(NAME_KEY, name)
            }
            if (accountId != null) {
                addQueryParam(TokenDetailsDeepLinkHandler.ACCOUNT_ID_KEY, accountId)
            }
        }.build()
    }

    private fun isTangemPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload.containsKey(TokenDetailsDeepLinkHandler.TYPE_KEY) &&
            payload.containsKey(TokenDetailsDeepLinkHandler.NETWORK_ID_KEY) &&
            payload.containsKey(TokenDetailsDeepLinkHandler.TOKEN_ID_KEY) &&
            payload.containsKey(TokenDetailsDeepLinkHandler.WALLET_ID_KEY)
    }

    private fun isJointAccountPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload[JointAccountDeepLinkHandler.TYPE_KEY] in jointAccountTypes &&
            !payload[JointAccountDeepLinkHandler.WALLET_ID_KEY].isNullOrBlank() &&
            !payload[JointAccountDeepLinkHandler.ACCOUNT_ID_KEY].isNullOrBlank()
    }

    private fun buildJointAccountNotificationDeeplink(payload: Map<String, String>): String? {
        val type = payload[JointAccountDeepLinkHandler.TYPE_KEY] ?: return null
        val walletId = payload[JointAccountDeepLinkHandler.WALLET_ID_KEY]?.takeIf(String::isNotBlank) ?: return null
        val accountId = payload[JointAccountDeepLinkHandler.ACCOUNT_ID_KEY]?.takeIf(String::isNotBlank) ?: return null
        val entry = when (type) {
            NotificationType.JointMembers.type -> JointAccountDeepLinkHandler.ENTRY_MEMBERS
            NotificationType.JointOverview.type -> JointAccountDeepLinkHandler.ENTRY_OVERVIEW
            NotificationType.JointTokens.type -> null
            else -> return null
        }

        return deepLinkBuilder(key = JointAccountDeepLinkHandler.DEEPLINK_KEY).apply {
            if (entry != null) {
                addQueryParam(JointAccountDeepLinkHandler.ENTRY_KEY, entry)
            }
            addQueryParam(JointAccountDeepLinkHandler.WALLET_ID_KEY, walletId)
            addQueryParam(JointAccountDeepLinkHandler.ACCOUNT_ID_KEY, accountId)
            addQueryParam(JointAccountDeepLinkHandler.TYPE_KEY, type)
        }.build()
    }

    private fun isTangemPayPushNotificationPayload(payload: Map<String, String>): Boolean {
        return payload.containsKey(TangemPayMainDeepLinkHandler.CUSTOMER_WALLET_ID_KEY) &&
            payload[TangemPayMainDeepLinkHandler.TYPE_KEY]?.let(TangemPayPushNotificationType::fromValue) != null
    }

    private fun isConvertedToTangemPayDeeplink(payload: Map<String, String>): Boolean {
        val tangemPayDeeplink = buildTangemPayNotificationDeeplink(payload) ?: return false
        return convert(payload) == tangemPayDeeplink
    }

    private fun buildTangemPayNotificationDeeplink(payload: Map<String, String>): String? {
        val walletId = payload[TangemPayMainDeepLinkHandler.CUSTOMER_WALLET_ID_KEY]
        val type = payload[TangemPayMainDeepLinkHandler.TYPE_KEY]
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

private const val DEEPLINK_KEY = "deeplink"
private const val WEBLINK_KEY = "link"
private const val NAME_KEY = "name"