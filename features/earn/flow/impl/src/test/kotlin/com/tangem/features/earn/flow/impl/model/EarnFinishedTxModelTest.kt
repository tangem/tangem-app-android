package com.tangem.features.earn.flow.impl.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.ui.ds2.statusscreen.TangemStatusIcon
import com.tangem.core.ui.ds2.statusscreen.TangemStatusScreen
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.network.TxInfo
import com.tangem.features.earn.flow.api.EarnFinishedTxComponent
import com.tangem.features.earn.product.api.product.EarnProduct
import com.tangem.features.earn.product.api.session.EarnFinishedTx
import com.tangem.features.earn.product.api.session.EarnFinishedTxLoader
import com.tangem.features.earn.product.api.session.EarnFlowExit
import com.tangem.features.earn.product.api.session.EarnResultAsset
import com.tangem.features.earn.product.api.session.EarnResultButton
import com.tangem.features.earn.product.api.session.EarnTxStatus
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.Instant
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class EarnFinishedTxModelTest {

    private val vaultLoader: EarnFinishedTxLoader = mockk()
    private val otherLoader: EarnFinishedTxLoader = mockk()
    private val statuses: EarnFlowStatuses = mockk()
    private val links: EarnFlowLinks = mockk(relaxed = true)
    private val callback: EarnFinishedTxComponent.ModelCallback = mockk(relaxed = true)
    private val converter = EarnFlowConverter()

    private val vaultProduct: EarnProduct = mockk {
        every { id } returns EarnProductId("vault")
        every { provider } returns testFlowProduct.provider
    }

    private val loaderParams = EarnFinishedTxLoader.Params(
        userWalletId = testUserWalletId,
        currency = testEthereum,
        transactionId = TX_ID,
    )

    @BeforeEach
    fun setUp() {
        clearMocks(vaultLoader, otherLoader, statuses, links, callback)
        coEvery { otherLoader.load(any()) } returns null
        coEvery { vaultLoader.load(loaderParams) } returns finishedTx
        every { statuses.currency(any()) } returns flowOf(testStatus())
        every { statuses.appCurrency() } returns flowOf(AppCurrency.Default)
        every { links.explorerUrl(txHash = "0xsettlement", currency = testEthereum) } returns EXPLORER_URL
    }

    @Test
    fun `GIVEN loader owns the operation WHEN model created THEN shows its result with amount, date and explorer`() =
        runTest {
            // Arrange
            val expectedSubtitle = converter.amountAndDate(
                timestamp = COMPLETED_AT.toEpochMilliseconds(),
                amount = BigDecimal("1.49"),
                status = testStatus(),
                appCurrency = AppCurrency.Default,
            )

            // Act
            val model = createModel()
            advanceUntilIdle()

            // Assert
            val result = model.result.value
            assertThat(result?.title).isEqualTo(finishedTx.result.title)
            assertThat(result?.subtitle).isEqualTo(expectedSubtitle)
            assertThat(result?.variant).isEqualTo(TangemStatusScreen.Variant.Success)
            assertThat(result?.explorer).isNotNull()
            verify(exactly = 0) { callback.onFinished(any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN shown result WHEN explorer clicked THEN opens the settlement link`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.result.value?.explorer?.onExploreClick?.invoke()

        // Assert
        verify(exactly = 1) { links.open(EXPLORER_URL) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN no loader owns the operation WHEN model created THEN finishes`() = runTest {
        // Arrange
        coEvery { vaultLoader.load(any()) } returns null

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.result.value).isNull()
        verify(exactly = 1) { callback.onFinished(EarnFlowExit.Done) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN operation of an unknown product WHEN model created THEN finishes`() = runTest {
        // Arrange
        coEvery { vaultLoader.load(any()) } returns finishedTx.copy(productId = EarnProductId("lending"))

        // Act
        val model = createModel()
        advanceUntilIdle()

        // Assert
        assertThat(model.result.value).isNull()
        verify(exactly = 1) { callback.onFinished(EarnFlowExit.Done) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN shown result WHEN back pressed THEN finishes`() = runTest {
        // Arrange
        val model = createModel()
        advanceUntilIdle()

        // Act
        model.onBack()

        // Assert
        verify(exactly = 1) { callback.onFinished(EarnFlowExit.Done) }
        model.onDestroy()
    }

    private fun TestScope.createModel() = EarnFinishedTxModel(
        dispatchers = createTestingCoroutineDispatcherProvider(),
        paramsContainer = MutableParamsContainer(
            EarnFinishedTxComponent.Params(
                userWalletId = testUserWalletId,
                currency = testEthereum,
                transactionId = TX_ID,
                callback = callback,
            ),
        ),
        loaders = linkedSetOf(otherLoader, vaultLoader),
        products = setOf(vaultProduct),
        statuses = statuses,
        converter = converter,
        links = links,
    )

    private val finishedTx = EarnFinishedTx(
        productId = EarnProductId("vault:gteth"),
        status = EarnTxStatus(status = TxInfo.TransactionStatus.Confirmed),
        result = testResult(primary = EarnResultButton(resourceReference(0), EarnFlowExit.Done))
            .copy(asset = EarnResultAsset.Status(TangemStatusIcon.Kind.Checkmark), isExplorerShown = true),
        explorerHash = "0xsettlement",
        amount = BigDecimal("1.49"),
        timestamp = COMPLETED_AT,
    )

    private companion object {
        const val TX_ID = "tx-1"
        const val EXPLORER_URL = "https://etherscan.io/tx/0xsettlement"
        val COMPLETED_AT: Instant = Instant.parse("2026-12-01T10:00:00Z")
    }
}