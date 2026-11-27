package com.tangem.features.onramp.success.entity.conterter

import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.common.ui.R
import com.tangem.common.ui.expressStatus.state.ExpressLinkUM
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.onramp.model.OnrampCurrency
import com.tangem.domain.onramp.model.OnrampStatus
import com.tangem.domain.onramp.model.cache.OnrampTransaction
import com.tangem.features.onramp.success.entity.OnrampSuccessComponentUM
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SetOnrampSuccessContentConverterTest {

    private val cryptoCurrency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum)
    private val currencyName = cryptoCurrency.name

    private val transaction = OnrampTransaction(
        txId = "tx",
        userWalletId = UserWalletId(stringValue = "0011"),
        fromAmount = BigDecimal("100"),
        fromCurrency = OnrampCurrency(name = "Euro", code = "EUR", image = null, precision = 2, unit = "€"),
        toAmount = BigDecimal("0.05"),
        toCurrencyId = "ethereum",
        status = OnrampStatus.Status.Created,
        externalTxUrl = null,
        externalTxId = null,
        timestamp = 0L,
        providerName = "Provider",
        providerImageUrl = "",
        providerType = "type",
        redirectUrl = "",
        paymentMethod = "card",
        residency = "ES",
    )

    private val converter = SetOnrampSuccessContentConverter(
        cryptoCurrency = cryptoCurrency,
        transaction = transaction,
        goToProviderClick = {},
        onCopyClick = {},
    )

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN status WHEN convert THEN status title matches status`(model: StatusTitleModel) {
        // Arrange
        val status = onrampStatus(status = model.status)

        // Act
        val actual = converter.convert(status).asContent()

        // Assert
        assertThat(actual.activeStatus).isEqualTo(model.status)
        assertThat(actual.statusTitle).isEqualTo(model.expected)
    }

    @ParameterizedTest
    @CsvSource(
        "Finished, Success",
        "Failed, Error",
        "Expired, Error",
        "Refunded, Error",
        "Verifying, Warning",
        "RefundInProgress, Warning",
        "Paused, Warning",
        "Created, Info",
    )
    fun `GIVEN status WHEN convert THEN status variant matches status`(
        status: OnrampStatus.Status,
        expected: TangemStatusScreen.Variant,
    ) {
        // Arrange
        val onrampStatus = onrampStatus(status = status)

        // Act
        val actual = converter.convert(onrampStatus).asContent()

        // Assert
        assertThat(actual.statusVariant).isEqualTo(expected)
    }

    @Test
    fun `GIVEN external tx id WHEN convert THEN transaction id is the external one`() {
        // Arrange
        val status = onrampStatus(externalTxId = "ext-123")

        // Act
        val actual = converter.convert(status).asContent()

        // Assert
        assertThat(actual.transactionId).isEqualTo("ext-123")
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = ["   "])
    fun `GIVEN missing or blank external tx id WHEN convert THEN transaction id falls back to express tx id`(
        externalTxId: String?,
    ) {
        // Arrange
        val status = onrampStatus(externalTxId = externalTxId)

        // Act
        val actual = converter.convert(status).asContent()

        // Assert
        assertThat(actual.transactionId).isEqualTo("tx")
    }

    @Test
    fun `GIVEN no external tx id WHEN transaction id clicked THEN express tx id copied`() {
        // Arrange
        val copied = mutableListOf<String>()
        val copyingConverter = SetOnrampSuccessContentConverter(
            cryptoCurrency = cryptoCurrency,
            transaction = transaction,
            goToProviderClick = {},
            onCopyClick = { copied += it },
        )
        val content = copyingConverter.convert(onrampStatus(externalTxId = null)).asContent()

        // Act
        content.onTransactionIdClick()

        // Assert
        assertThat(copied).containsExactly("tx")
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = ["   "])
    fun `GIVEN missing or blank external tx id WHEN convert THEN status link copies express tx id`(
        externalTxId: String?,
    ) {
        // Arrange
        val copied = mutableListOf<String>()
        val copyingConverter = SetOnrampSuccessContentConverter(
            cryptoCurrency = cryptoCurrency,
            transaction = transaction,
            goToProviderClick = {},
            onCopyClick = { copied += it },
        )
        val content = copyingConverter.convert(onrampStatus(externalTxId = externalTxId)).asContent()

        // Act
        (content.statusBlock.link as ExpressLinkUM.Content).onClick()

        // Assert
        assertThat(copied).containsExactly("tx")
    }

    private fun OnrampSuccessComponentUM.asContent() = this as OnrampSuccessComponentUM.Content

    private fun onrampStatus(
        status: OnrampStatus.Status = OnrampStatus.Status.Paid,
        externalTxId: String? = null,
    ) = OnrampStatus(
        txId = "tx",
        providerId = "provider",
        payoutAddress = "0xaddress",
        status = status,
        failReason = null,
        externalTxId = externalTxId,
        externalTxUrl = null,
        payoutHash = null,
        createdAt = "2024-01-01T00:00:00Z",
        fromCurrencyCode = "EUR",
        fromAmount = "100",
        toContractAddress = "",
        toNetwork = "ethereum",
        toDecimals = "18",
        toAmount = "0.05",
        toActualAmount = null,
        paymentMethod = "card",
        countryCode = "ES",
    )

    data class StatusTitleModel(val status: OnrampStatus.Status, val expected: TextReference)

    private fun provideTestModels(): List<StatusTitleModel> {
        val name = wrappedList<Any>(currencyName)
        val receiving = resourceReference(R.string.express_exchange_status_receiving_active)
        val failed = resourceReference(R.string.express_exchange_status_failed)
        return listOf(
            StatusTitleModel(OnrampStatus.Status.Created, receiving),
            StatusTitleModel(OnrampStatus.Status.WaitingForPayment, receiving),
            StatusTitleModel(
                OnrampStatus.Status.PaymentProcessing,
                resourceReference(R.string.express_exchange_status_confirming_active),
            ),
            StatusTitleModel(
                OnrampStatus.Status.Verifying,
                resourceReference(R.string.express_exchange_status_verifying),
            ),
            StatusTitleModel(OnrampStatus.Status.Paid, resourceReference(R.string.express_status_buying_active, name)),
            StatusTitleModel(
                OnrampStatus.Status.Sending,
                resourceReference(R.string.express_exchange_status_sending_active, name),
            ),
            StatusTitleModel(OnrampStatus.Status.Finished, resourceReference(R.string.express_status_bought, name)),
            StatusTitleModel(
                OnrampStatus.Status.RefundInProgress,
                resourceReference(R.string.express_exchange_status_refunding),
            ),
            StatusTitleModel(
                OnrampStatus.Status.Refunded,
                resourceReference(R.string.express_exchange_status_refunded),
            ),
            StatusTitleModel(OnrampStatus.Status.Paused, resourceReference(R.string.express_exchange_status_paused)),
            StatusTitleModel(OnrampStatus.Status.Expired, failed),
            StatusTitleModel(OnrampStatus.Status.Failed, failed),
        )
    }
}