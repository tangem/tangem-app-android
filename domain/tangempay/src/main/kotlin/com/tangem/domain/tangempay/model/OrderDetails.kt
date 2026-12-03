package com.tangem.domain.tangempay.model

import com.tangem.domain.models.account.TangemPayTariffPlanTransition

sealed interface OrderDetails {

    data class CardFreeze(val productInstanceId: String) : OrderDetails

    data class CardUnfreeze(val productInstanceId: String) : OrderDetails

    data class CardClose(val productInstanceId: String) : OrderDetails

    data class CardActivationPlastic(val productInstanceId: String) : OrderDetails

    data class CardReissueVirtual(val productInstanceId: String) : OrderDetails

    data class CardReissuePlastic(
        val sourceProductInstanceId: String,
        val productInstanceId: String?,
        val embossName: String?,
    ) : OrderDetails

    data class CardIssueVirtual(
        val specificationName: String,
        val customerWalletAddress: String,
        val embossName: String?,
        val productInstanceId: String?,
        val paymentAccountId: String?,
    ) : OrderDetails

    data class CardIssueVirtualKyc(
        val specificationName: String,
        val customerWalletAddress: String,
        val embossName: String?,
        val productInstanceId: String?,
        val paymentAccountId: String?,
    ) : OrderDetails

    data class CardIssueVirtualKycV2(
        val specificationName: String,
        val customerWalletAddress: String,
        val embossName: String?,
        val productInstanceId: String?,
        val paymentAccountId: String?,
    ) : OrderDetails

    data class CardIssuePlastic(
        val specificationName: String,
        val customerWalletAddress: String,
        val embossName: String?,
        val productInstanceId: String?,
        val paymentAccountId: String?,
    ) : OrderDetails

    data class AccountIssueVirtual(
        val specificationName: String,
        val depositAddress: String,
        val productInstanceId: String?,
        val paymentAccountId: String?,
        val automationId: String?,
    ) : OrderDetails

    data class AccountIssueBankingRain(
        val specificationName: String,
        val depositAddress: String,
        val productInstanceId: String?,
        val paymentAccountId: String?,
        val automationId: String?,
    ) : OrderDetails

    data class AccountIssueBankingMoonpay(
        val specificationName: String,
        val depositAddress: String,
        val productInstanceId: String?,
        val paymentAccountId: String?,
        val termsDocuments: List<TermsDocument>,
        val verificationUrl: String?,
    ) : OrderDetails {

        data class TermsDocument(
            val id: String,
            val displayName: String,
            val url: String,
        )
    }

    data class Withdrawal(
        val chainId: Int,
        val transactionHash: String?,
    ) : OrderDetails

    data class BankOfframp(
        val chainId: Int,
        val transactionHash: String?,
        val bankAccountId: String?,
        val withdrawData: WithdrawData?,
    ) : OrderDetails {

        data class WithdrawData(
            val hash: String,
            val salt: String,
            val senderAddress: String,
            val structuredData: String,
        )
    }

    data class BankOfframpMoonpay(
        val productInstanceId: String,
        val bankAccountId: String?,
        val depositAddress: String?,
    ) : OrderDetails

    data class SmartContractIssue(val chainId: Int) : OrderDetails

    data class TariffPlanTransition(
        val customerWalletAddress: String,
        val targetTariffPlanId: String,
        val transitionType: TangemPayTariffPlanTransition.Type,
    ) : OrderDetails

    data class Onboarding(
        val customerWalletAddress: String,
        val tariffPlanTransition: TariffPlanTransition?,
        val accountIssueBankingDepositAddress: String?,
        val tariffPlanTransitionOrderId: String?,
        val accountIssueBankingOrderId: String?,
    ) : OrderDetails {

        data class TariffPlanTransition(
            val targetTariffPlanId: String,
            val transitionType: TangemPayTariffPlanTransition.Type,
        )
    }

    data object Unknown : OrderDetails
}