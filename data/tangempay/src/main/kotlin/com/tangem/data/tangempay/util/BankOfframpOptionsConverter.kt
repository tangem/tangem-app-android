package com.tangem.data.tangempay.util

import com.tangem.domain.tangempay.model.FeeCalculationType
import com.tangem.domain.tangempay.model.bankofframp.BankOfframpOptions
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.OfframpDestination
import com.tangem.domain.tangempay.model.bankofframp.OfframpEta
import com.tangem.domain.tangempay.model.bankofframp.OfframpFee
import com.tangem.domain.tangempay.model.bankofframp.OfframpSource
import com.tangem.domain.tangempay.model.bankofframp.OfframpToken
import com.tangem.spend.datasource.tangempay.models.response.BankOfframpOptionsResponse
import com.tangem.utils.converter.Converter
import java.util.Locale

/**
 * Converts the off-ramp routes. The token catalog and the rail list are backend configuration rather than a
 * closed contract, so an entry this app cannot describe — an unknown rail, a token without a contract address,
 * a rail without a fee or an ETA — is dropped instead of failing the whole response. A rail that does not say it
 * accepts third-party or business recipients is read as not accepting them.
 */
internal object BankOfframpOptionsConverter :
    Converter<BankOfframpOptionsResponse.Result, BankOfframpOptions> {

    private const val FEDWIRE_RAIL = "FEDWIRE"

    override fun convert(value: BankOfframpOptionsResponse.Result) = BankOfframpOptions(
        sources = value.sources.orEmpty().mapNotNull(::convertSource),
        // `WIRE` and `FEDWIRE` collapse into one rail, and the rail sheet tells the routes apart by rail alone.
        destinations = value.destinations.orEmpty()
            .mapNotNull(::convertDestination)
            .distinctBy(OfframpDestination::rail),
    )

    private fun convertSource(value: BankOfframpOptionsResponse.Source): OfframpSource? {
        val tokens = value.tokens.orEmpty().mapNotNull(::convertToken).ifEmpty { return null }
        return OfframpSource(
            networkName = value.name?.takeIf(String::isNotBlank) ?: return null,
            isTestnet = value.isTestnet == true,
            chainId = value.chainId ?: return null,
            tokens = tokens,
        )
    }

    private fun convertToken(value: BankOfframpOptionsResponse.Token): OfframpToken? {
        return OfframpToken(
            symbol = value.symbol?.takeIf(String::isNotBlank) ?: return null,
            contractAddress = value.contractAddress?.takeIf(String::isNotBlank) ?: return null,
        )
    }

    private fun convertDestination(value: BankOfframpOptionsResponse.Destination): OfframpDestination? {
        return OfframpDestination(
            rail = convertRail(value.rail) ?: return null,
            currency = value.currency?.takeIf(String::isNotBlank),
            fee = value.fee?.let(::convertFee) ?: return null,
            eta = value.eta?.let(::convertEta) ?: return null,
            amountLimits = value.amountLimits?.let(AmountLimitsConverter::convert),
            isThirdPartyEnabled = value.isThirdPartyEnabled == true,
            isBusinessEnabled = value.isBusinessEnabled == true,
        )
    }

    fun convertFee(value: BankOfframpOptionsResponse.Fee): OfframpFee? {
        return OfframpFee(
            name = value.name?.takeIf(String::isNotBlank),
            calculationType = convertCalculationType(value.calculationType) ?: return null,
            amount = value.amount ?: return null,
            currency = value.currency?.takeIf(String::isNotBlank) ?: return null,
            description = value.description?.takeIf(String::isNotBlank),
            fixedAmount = value.fixedAmount,
        )
    }

    fun convertEta(value: BankOfframpOptionsResponse.Eta): OfframpEta? {
        return OfframpEta(
            minDays = value.minDays ?: return null,
            maxDays = value.maxDays ?: return null,
        )
    }

    /** The catalog spells the wire rail either `WIRE` or `FEDWIRE`; outgoing payloads always say `WIRE`. */
    private fun convertRail(value: String?): BankRail? = when (value?.uppercase(Locale.US)) {
        BankRail.ACH.name -> BankRail.ACH
        BankRail.WIRE.name, FEDWIRE_RAIL -> BankRail.WIRE
        BankRail.SPEI.name -> BankRail.SPEI
        BankRail.SEPA.name -> BankRail.SEPA
        else -> null
    }

    private fun convertCalculationType(value: String?): FeeCalculationType? = when (value?.uppercase(Locale.US)) {
        null, FeeCalculationType.FIXED.name -> FeeCalculationType.FIXED
        FeeCalculationType.PERCENTAGE.name -> FeeCalculationType.PERCENTAGE
        else -> null
    }
}