package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRiskDto
import com.tangem.utils.converter.Converter
import kotlinx.datetime.Instant
import java.math.BigInteger
import javax.inject.Inject
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/** Throws on malformed data */
internal class EarnVaultMarketConverter @Inject constructor() : Converter<EarnVaultMarketDto, EarnVaultMarket> {

    override fun convert(value: EarnVaultMarketDto): EarnVaultMarket = EarnVaultMarket(
        id = EarnVaultMarketId(vaultId = value.vaultId, networkId = value.network),
        name = value.name,
        risk = value.risk.toDomain(),
        token = EarnVaultToken(
            symbol = value.token.symbol,
            contractAddress = value.token.address,
            decimals = value.token.decimals,
        ),
        vaultAddress = value.vaultAddress,
        isWrapNative = value.isWrapNative,
        wrappedTokenAddress = value.wrappedToken,
        wrapGasLimit = value.wrapGasLimit?.let(::positiveGasLimit),
        unwrapGasLimit = value.unwrapGasLimit?.let(::positiveGasLimit),
        isGaslessDeposits = value.isGaslessDeposits,
        isApprovalResetRequired = value.isApprovalResetRequired,
        currentApy = value.currentApy,
        projectionApy = value.projectionApy,
        performanceFee = value.performanceFee,
        managementFee = value.managementFee,
        curator = EarnVaultCurator(name = value.curator.name, url = value.curator.url),
        description = value.description,
        auditReportUrl = value.auditReportUrl,
        withdrawalPeriod = value.withdrawalHours.hours,
        unitLock = value.unitLockSeconds.seconds,
        isDepositsEnabled = value.isDepositsEnabled,
        isWithdrawalsEnabled = value.isWithdrawalsEnabled,
        asOf = Instant.parse(value.asOf),
        isStale = value.isStale,
    )

    private fun positiveGasLimit(value: String): BigInteger {
        val gasLimit = BigInteger(value)
        require(gasLimit.signum() > 0) { "Gas limit $value is not positive" }
        return gasLimit
    }

    private fun EarnVaultRiskDto.toDomain(): EarnVaultRisk = when (this) {
        EarnVaultRiskDto.LOW -> EarnVaultRisk.LOW
        EarnVaultRiskDto.MEDIUM -> EarnVaultRisk.MEDIUM
        EarnVaultRiskDto.HIGH -> EarnVaultRisk.HIGH
        EarnVaultRiskDto.UNKNOWN -> EarnVaultRisk.UNKNOWN
    }
}