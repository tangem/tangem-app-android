package com.tangem.data.tangempay.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankAccountDetails
import com.tangem.domain.tangempay.model.bankofframp.BankAccountType
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.Beneficiary
import com.tangem.domain.tangempay.model.bankofframp.MoonpayWithdrawDraft
import com.tangem.domain.tangempay.model.bankofframp.PostalAddress
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

internal class DefaultMoonpayWithdrawDraftStoreTest {

    private val spendPreferencesKeys = SpendPreferencesKeys()
    private val preferencesDataStore = MockStateDataStore(default = emptyPreferences())
    private val store = createStore(preferencesDataStore)

    @Test
    fun `GIVEN empty store WHEN getAll THEN empty list`() = runTest {
        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN saved drafts WHEN read by a new store over the same data THEN every field is restored`() = runTest {
        // Arrange
        val signed = draft(orderId = "order-2").copy(isTransferSigned = true)
        store.save(WALLET_A, draft())
        store.save(WALLET_A, signed)

        // Act
        val actual = createStore(preferencesDataStore).getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(draft(), signed).inOrder()
    }

    @ParameterizedTest
    @MethodSource("typedRecipients")
    fun `GIVEN draft with a typed recipient WHEN read by a new store THEN the recipient is restored`(
        recipient: BankAccountDetails,
    ) = runTest {
        // Arrange
        val withRecipient = draft().copy(recipient = recipient)
        store.save(WALLET_A, withRecipient)

        // Act
        val actual = createStore(preferencesDataStore).getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(withRecipient)
    }

    @Test
    fun `GIVEN stored recipient without a beneficiary WHEN getAll THEN the draft is read without it`() = runTest {
        // Arrange
        storeRaw(
            WALLET_A,
            value = "[{\"order_id\":\"order-1\",\"product_instance_id\":\"pi-eur\",\"amount\":\"500.00\"," +
                "\"rail_fee\":\"1.00\",\"network_fee\":\"0.01\",\"currency\":\"EUR\"," +
                "\"recipient_name\":\"Jane Doe\",\"account_number_tail\":\"3000\",\"created_at_millis\":1000," +
                "\"transfer_report_key\":\"report-1\",\"recipient\":{\"is_third_party\":false," +
                "\"account_number\":\"DE89370400440532013000\"}}]",
        )

        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(draft())
    }

    @Test
    fun `GIVEN saved draft WHEN saved again for the same order THEN replaced`() = runTest {
        // Arrange
        val updated = draft().copy(amount = BigDecimal("750.00"), isTransferSigned = true)
        store.save(WALLET_A, draft())

        // Act
        store.save(WALLET_A, updated)

        // Assert
        assertThat(store.getAll(WALLET_A)).containsExactly(updated)
    }

    @Test
    fun `GIVEN saved drafts WHEN remove one order THEN only the others stay`() = runTest {
        // Arrange
        store.save(WALLET_A, draft())
        store.save(WALLET_A, draft(orderId = "order-2"))

        // Act
        store.remove(WALLET_A, "order-1")

        // Assert
        assertThat(store.getAll(WALLET_A)).containsExactly(draft(orderId = "order-2"))
    }

    @Test
    fun `GIVEN drafts of two wallets WHEN clear one wallet THEN the other wallet keeps its drafts`() = runTest {
        // Arrange
        store.save(WALLET_A, draft())
        store.save(WALLET_B, draft(orderId = "order-2"))

        // Act
        store.clear(WALLET_A)

        // Assert
        assertThat(store.getAll(WALLET_A)).isEmpty()
        assertThat(store.getAll(WALLET_B)).containsExactly(draft(orderId = "order-2"))
    }

    @Test
    fun `GIVEN saved draft WHEN stored THEN written under the wallet's key with snake case fields`() = runTest {
        // Act
        store.save(WALLET_A, draft())

        // Assert
        val stored = preferencesDataStore.data.first()[
            stringPreferencesKey("money_account_moonpay_withdraw_drafts_${WALLET_A.stringValue}"),
        ]
        assertThat(stored).isEqualTo(
            "[{\"order_id\":\"order-1\",\"product_instance_id\":\"pi-eur\",\"amount\":\"500.00\"," +
                "\"rail_fee\":\"1.00\",\"network_fee\":\"0.01\",\"currency\":\"EUR\"," +
                "\"recipient_name\":\"Jane Doe\",\"account_number_tail\":\"3000\",\"created_at_millis\":1000," +
                "\"transfer_report_key\":\"report-1\",\"is_transfer_signed\":false}]",
        )
    }

    @Test
    fun `GIVEN unreadable stored drafts WHEN getAll THEN empty list`() = runTest {
        // Arrange
        storeRaw(WALLET_A, value = "{not a list")

        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN unreadable stored drafts WHEN draft saved THEN it replaces them`() = runTest {
        // Arrange
        storeRaw(WALLET_A, value = "{not a list")

        // Act
        store.save(WALLET_A, draft())

        // Assert
        assertThat(store.getAll(WALLET_A)).containsExactly(draft())
    }

    private suspend fun storeRaw(userWalletId: UserWalletId, value: String) {
        preferencesDataStore.updateData { preferences ->
            preferences.toMutablePreferences().apply {
                set(stringPreferencesKey("money_account_moonpay_withdraw_drafts_${userWalletId.stringValue}"), value)
            }
        }
    }

    private fun createStore(preferencesDataStore: DataStore<Preferences>) = DefaultMoonpayWithdrawDraftStore(
        prefs = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = preferencesDataStore,
        ),
        spendPreferencesKeys = spendPreferencesKeys,
        json = NetworkJsonFactory.create(),
    )

    private fun draft(orderId: String = "order-1") = MoonpayWithdrawDraft(
        orderId = orderId,
        productInstanceId = "pi-eur",
        amount = BigDecimal("500.00"),
        railFee = BigDecimal("1.00"),
        networkFee = BigDecimal("0.01"),
        currency = "EUR",
        recipientName = "Jane Doe",
        accountNumberTail = "3000",
        createdAtMillis = 1_000L,
        transferReportKey = "report-1",
    )

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")

        @JvmStatic
        fun typedRecipients() = listOf(
            BankAccountDetails(
                currency = "EUR",
                rail = BankRail.SEPA,
                isThirdParty = false,
                beneficiary = Beneficiary.Individual(firstName = "Jane", lastName = "Doe"),
                beneficiaryAddress = PostalAddress(
                    line1 = "Unter den Linden 1",
                    line2 = null,
                    city = "Berlin",
                    region = "Berlin",
                    postalCode = "10117",
                    countryCode = "DE",
                ),
                bankName = "Commerzbank",
                bankAddress = null,
                accountNumber = "DE89370400440532013000",
                routingNumber = null,
                accountType = null,
            ),
            BankAccountDetails(
                currency = "USD",
                rail = BankRail.ACH,
                isThirdParty = true,
                beneficiary = Beneficiary.Business(name = "Acme Inc"),
                beneficiaryAddress = PostalAddress(
                    line1 = "1 Main St",
                    line2 = "Suite 2",
                    city = "Austin",
                    region = "TX",
                    postalCode = "73301",
                    countryCode = "US",
                ),
                bankName = "Chase",
                bankAddress = PostalAddress(
                    line1 = "270 Park Ave",
                    line2 = null,
                    city = "New York",
                    region = "NY",
                    postalCode = "10017",
                    countryCode = "US",
                ),
                accountNumber = "123456789",
                routingNumber = "021000021",
                accountType = BankAccountType.CHECKING,
            ),
        )
    }
}