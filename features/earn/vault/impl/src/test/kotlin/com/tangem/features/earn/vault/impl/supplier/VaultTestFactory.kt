package com.tangem.features.earn.vault.impl.supplier

import com.tangem.blockchain.common.Blockchain
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.test.mock.earn.MockEarnVault
import kotlinx.datetime.Instant
import java.math.BigDecimal

internal object VaultTestFactory {

    const val ETHEREUM = "ethereum"

    fun createPosition(
        vaultId: String = "gteth",
        balance: BigDecimal = BigDecimal.ONE,
        pendingWithdraw: BigDecimal = BigDecimal.ZERO,
        earned: BigDecimal = BigDecimal.ZERO,
        wrappedOwed: BigDecimal = BigDecimal.ZERO,
        unitsLockedUntil: Instant? = null,
        asOf: Instant = Instant.parse("2026-11-23T10:00:00Z"),
        isStale: Boolean = false,
        isEarnedStale: Boolean = isStale,
    ) = EarnVaultPosition(
        marketId = EarnVaultMarketId(vaultId = vaultId, networkId = ETHEREUM),
        balance = balance,
        pendingWithdraw = pendingWithdraw,
        earned = earned,
        wrappedOwed = wrappedOwed,
        unitsLockedUntil = unitsLockedUntil,
        asOf = asOf,
        isStale = isStale,
        isEarnedStale = isEarnedStale,
    )

    fun createMarketState(
        currency: CryptoCurrency = MockCryptoCurrencyFactory().createCoin(Blockchain.Ethereum),
        vaultId: String = "gteth",
        market: EarnVaultMarket = MockEarnVault.createMarket(vaultId = vaultId),
        position: VaultPositionState = VaultPositionState.None,
        hasPendingTx: Boolean = false,
        source: StatusSource = StatusSource.ACTUAL,
    ) = VaultMarketState(
        currency = currency,
        market = market,
        address = "0xaddress",
        balance = BigDecimal.TEN,
        fiatRate = BigDecimal.ONE,
        hasPendingTx = hasPendingTx,
        position = position,
        source = source,
    )
}