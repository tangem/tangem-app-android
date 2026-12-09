package com.tangem.data.tangempay.store

import com.tangem.datasource.local.preferences.AppPreferencesStore
import com.tangem.datasource.local.preferences.utils.setJson
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.repository.MoonpayWithdrawDraftStore
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

internal class DefaultMoonpayWithdrawDraftStore(
    private val prefs: AppPreferencesStore,
    private val spendPreferencesKeys: SpendPreferencesKeys,
    private val json: Json,
) : MoonpayWithdrawDraftStore {

    private val serializer = ListSerializer(MoonpayWithdrawDraftDM.serializer())

    override suspend fun getAll(userWalletId: UserWalletId): List<MoonpayWithdrawDraft> {
        val key = spendPreferencesKeys.moneyAccountMoonpayWithdrawDrafts(userWalletId)
        return decode(prefs.data.first()[key]).map { it.toDomainModel() }
    }

    override suspend fun save(userWalletId: UserWalletId, draft: MoonpayWithdrawDraft) {
        val record = draft.toDataModel()
        edit(userWalletId) { current -> current.filterNot { it.orderId == record.orderId } + record }
    }

    override suspend fun remove(userWalletId: UserWalletId, orderId: String) {
        edit(userWalletId) { current -> current.filterNot { it.orderId == orderId } }
    }

    override suspend fun clear(userWalletId: UserWalletId) {
        val key = spendPreferencesKeys.moneyAccountMoonpayWithdrawDrafts(userWalletId)
        prefs.editData { preferences -> preferences.remove(key) }
    }

    private suspend fun edit(
        userWalletId: UserWalletId,
        transform: (List<MoonpayWithdrawDraftDM>) -> List<MoonpayWithdrawDraftDM>,
    ) {
        val key = spendPreferencesKeys.moneyAccountMoonpayWithdrawDrafts(userWalletId)
        prefs.editData { preferences ->
            val current = decode(preferences[key])
            preferences.setJson(key = key, json = json, serializer = serializer, value = transform(current))
        }
    }

    private fun decode(encoded: String?): List<MoonpayWithdrawDraftDM> {
        if (encoded == null) return emptyList()
        return try {
            json.decodeFromString(serializer, encoded)
        } catch (e: IllegalArgumentException) {
            TangemLogger.withTag(TAG).e("Stored MoonPay payout drafts cannot be read, they are dropped", e)
            emptyList()
        }
    }

    private fun MoonpayWithdrawDraft.toDataModel() = MoonpayWithdrawDraftDM(
        orderId = orderId,
        productInstanceId = productInstanceId,
        amount = amount.toPlainString(),
        railFee = railFee.toPlainString(),
        networkFee = networkFee.toPlainString(),
        currency = currency,
        recipientName = recipientName,
        accountNumberTail = accountNumberTail,
        createdAtMillis = createdAtMillis,
        transferReportKey = transferReportKey,
        isTransferSigned = isTransferSigned,
        recipient = recipient?.toDataModel(),
    )

    private fun MoonpayWithdrawDraftDM.toDomainModel() = MoonpayWithdrawDraft(
        orderId = orderId,
        productInstanceId = productInstanceId,
        amount = amount.toBigDecimal(),
        railFee = railFee.toBigDecimal(),
        networkFee = networkFee.toBigDecimal(),
        currency = currency,
        recipientName = recipientName,
        accountNumberTail = accountNumberTail,
        createdAtMillis = createdAtMillis,
        transferReportKey = transferReportKey,
        isTransferSigned = isTransferSigned,
        recipient = recipient?.toDomainModel(),
    )
}

private const val TAG = "DefaultMoonpayWithdrawDraftStore"

@Serializable
internal data class MoonpayWithdrawDraftDM(
    @SerialName("order_id") val orderId: String,
    @SerialName("product_instance_id") val productInstanceId: String,
    @SerialName("amount") val amount: String,
    @SerialName("rail_fee") val railFee: String,
    @SerialName("network_fee") val networkFee: String,
    @SerialName("currency") val currency: String,
    @SerialName("recipient_name") val recipientName: String,
    @SerialName("account_number_tail") val accountNumberTail: String,
    @SerialName("created_at_millis") val createdAtMillis: Long,
    @SerialName("transfer_report_key") val transferReportKey: String,
    @SerialName("is_transfer_signed") val isTransferSigned: Boolean = false,
    @SerialName("recipient") val recipient: MoonpayWithdrawRecipientDM? = null,
)