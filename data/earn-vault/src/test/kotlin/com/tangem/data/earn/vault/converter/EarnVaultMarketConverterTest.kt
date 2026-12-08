package com.tangem.data.earn.vault.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultCuratorDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRiskDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTokenDto
import com.tangem.test.core.ProvideTestModels
import kotlinx.datetime.Instant
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class EarnVaultMarketConverterTest {

    private val converter = EarnVaultMarketConverter()

    @Test
    fun `GIVEN full market dto WHEN convert THEN all fields mapped`() {
        // Arrange
        val dto = createMarketDto()

        // Act
        val actual = converter.convert(dto)

        // Assert
        assertThat(actual).isEqualTo(createExpectedMarket())
    }

    @Test
    fun `GIVEN native token without address WHEN convert THEN contractAddress is null`() {
        // Arrange
        val dto = createMarketDto(token = EarnVaultTokenDto(symbol = "ETH", address = null, decimals = 18))

        // Act
        val actual = converter.convert(dto)

        // Assert
        assertThat(actual).isEqualTo(
            createExpectedMarket().copy(token = EarnVaultToken(symbol = "ETH", contractAddress = null, decimals = 18)),
        )
    }

    @Test
    fun `GIVEN null currentApy and projectionApy WHEN convert THEN both null`() {
        // Arrange
        val dto = createMarketDto(currentApy = null, projectionApy = null)

        // Act
        val actual = converter.convert(dto)

        // Assert
        assertThat(actual).isEqualTo(createExpectedMarket().copy(currentApy = null, projectionApy = null))
    }

    @Test
    fun `GIVEN unknown risk WHEN convert THEN UNKNOWN`() {
        // Arrange
        val dto = createMarketDto(risk = EarnVaultRiskDto.UNKNOWN)

        // Act
        val actual = converter.convert(dto)

        // Assert
        assertThat(actual).isEqualTo(createExpectedMarket().copy(risk = EarnVaultRisk.UNKNOWN))
    }

    @Test
    fun `GIVEN missing gas limits WHEN convert THEN null`() {
        // Arrange
        val dto = createMarketDto(wrapGasLimit = null, unwrapGasLimit = null)

        // Act
        val actual = converter.convert(dto)

        // Assert
        assertThat(actual).isEqualTo(createExpectedMarket().copy(wrapGasLimit = null, unwrapGasLimit = null))
    }

    @Test
    fun `GIVEN malformed asOf WHEN convert THEN throws`() {
        // Arrange
        val dto = createMarketDto(asOf = "yesterday")

        // Act
        val actual = runCatching { converter.convert(dto) }.exceptionOrNull()

        // Assert
        assertThat(actual).isNotNull()
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN gas limits WHEN convert THEN only positive ones are accepted`(model: GasLimitModel) {
        // Arrange
        val dto = createMarketDto(wrapGasLimit = model.wrapGasLimit, unwrapGasLimit = model.unwrapGasLimit)

        // Act
        val actual = runCatching { converter.convert(dto) }

        // Assert
        assertThat(actual.exceptionOrNull()?.javaClass).isEqualTo(model.expectedError)
        assertThat(actual.getOrNull()).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        GasLimitModel(
            wrapGasLimit = "1",
            unwrapGasLimit = "70000",
            expected = createExpectedMarket().copy(wrapGasLimit = BigInteger.ONE, unwrapGasLimit = BigInteger("70000")),
        ),
        GasLimitModel(wrapGasLimit = "0", expectedError = IllegalArgumentException::class.java),
        GasLimitModel(wrapGasLimit = "-1", expectedError = IllegalArgumentException::class.java),
        GasLimitModel(unwrapGasLimit = "0", expectedError = IllegalArgumentException::class.java),
        GasLimitModel(unwrapGasLimit = "-1", expectedError = IllegalArgumentException::class.java),
    )

    data class GasLimitModel(
        val wrapGasLimit: String = "45000",
        val unwrapGasLimit: String = "60000",
        val expected: EarnVaultMarket? = null,
        val expectedError: Class<out Throwable>? = null,
    )

    private fun createExpectedMarket() = EarnVaultMarket(
        id = EarnVaultMarketId(vaultId = "gtusdc", networkId = "ethereum"),
        name = "Gauntlet USDC",
        risk = EarnVaultRisk.MEDIUM,
        token = EarnVaultToken(symbol = "USDC", contractAddress = USDC_ADDRESS, decimals = 6),
        vaultAddress = "0xvault",
        isWrapNative = false,
        wrappedTokenAddress = null,
        wrapGasLimit = BigInteger("45000"),
        unwrapGasLimit = BigInteger("60000"),
        isGaslessDeposits = false,
        isApprovalResetRequired = true,
        currentApy = BigDecimal("0.0509"),
        projectionApy = BigDecimal("0.0512"),
        performanceFee = BigDecimal("0.1"),
        managementFee = BigDecimal("0.01"),
        curator = EarnVaultCurator(name = "Gauntlet", url = "https://gauntlet.xyz"),
        description = "USDC vault",
        auditReportUrl = "https://audit",
        withdrawalPeriod = 72.hours,
        unitLock = 1.days,
        isDepositsEnabled = true,
        isWithdrawalsEnabled = false,
        asOf = Instant.parse("2026-11-23T10:00:00Z"),
        isStale = true,
    )

    private companion object {
        const val USDC_ADDRESS = "0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48"

        @Suppress("LongParameterList")
        fun createMarketDto(
            token: EarnVaultTokenDto = EarnVaultTokenDto(symbol = "USDC", address = USDC_ADDRESS, decimals = 6),
            risk: EarnVaultRiskDto = EarnVaultRiskDto.MEDIUM,
            currentApy: BigDecimal? = BigDecimal("0.0509"),
            projectionApy: BigDecimal? = BigDecimal("0.0512"),
            wrapGasLimit: String? = "45000",
            unwrapGasLimit: String? = "60000",
            asOf: String = "2026-11-23T10:00:00Z",
        ) = EarnVaultMarketDto(
            vaultId = "gtusdc",
            name = "Gauntlet USDC",
            risk = risk,
            network = "ethereum",
            chainFamily = EarnVaultChainFamilyDto.EVM,
            chainId = 1,
            token = token,
            vaultAddress = "0xvault",
            isWrapNative = false,
            wrappedToken = null,
            wrapGasLimit = wrapGasLimit,
            unwrapGasLimit = unwrapGasLimit,
            isGaslessDeposits = false,
            isApprovalResetRequired = true,
            currentApy = currentApy,
            projectionApy = projectionApy,
            performanceFee = BigDecimal("0.1"),
            managementFee = BigDecimal("0.01"),
            curator = EarnVaultCuratorDto(name = "Gauntlet", url = "https://gauntlet.xyz"),
            description = "USDC vault",
            auditReportUrl = "https://audit",
            withdrawalHours = 72,
            unitLockSeconds = 86_400,
            isDepositsEnabled = true,
            isWithdrawalsEnabled = false,
            asOf = asOf,
            isStale = true,
        )
    }
}