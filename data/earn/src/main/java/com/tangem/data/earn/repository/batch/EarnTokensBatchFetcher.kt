package com.tangem.data.earn.repository.batch

import com.tangem.blockchain.common.Blockchain
import com.tangem.blockchainsdk.utils.fromNetworkId
import com.tangem.data.common.currency.CryptoCurrencyFactory
import com.tangem.data.earn.converter.EarnTokenConverter
import com.tangem.data.earn.repository.DefaultEarnRepository.Companion.FIRST_PAGE
import com.tangem.data.earn.repository.createCryptoCurrencyForEarnToken
import com.tangem.datasource.api.common.response.getOrThrow
import com.tangem.datasource.api.tangemTech.TangemTechApi
import com.tangem.datasource.api.tangemTech.models.EarnResponse
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.earn.model.EarnTokensListConfig
import com.tangem.domain.earn.model.withVaultsIf
import com.tangem.domain.models.earn.EarnTokenWithCurrency
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.pagination.BatchFetchResult
import com.tangem.pagination.exception.EndOfPaginationException
import com.tangem.pagination.fetcher.BatchFetcher
import com.tangem.pagination.fetcher.DistinctPagesFilter
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

internal class EarnTokensBatchFetcher(
    private val tangemTechApi: TangemTechApi,
    private val batchSize: Int,
    private val userWalletsListRepository: UserWalletsListRepository,
    private val cryptoCurrencyFactory: CryptoCurrencyFactory,
    private val apyType: String,
    private val vaultRowsLoader: EarnVaultRowsLoader,
) : BatchFetcher<EarnTokensListConfig, List<EarnTokenWithCurrency>> {

    private val state: MutableStateFlow<EarnTokensPaginationState?> = MutableStateFlow(null)
    private val distinctPages = DistinctPagesFilter { item: EarnTokenWithCurrency ->
        RowKey(
            tokenId = item.earnToken.tokenId,
            networkId = item.earnToken.networkId,
            type = item.earnToken.type,
            vaultId = item.earnToken.vault?.vaultId,
        )
    }

    override suspend fun fetchFirst(
        requestParams: EarnTokensListConfig,
    ): BatchFetchResult<List<EarnTokenWithCurrency>> {
        return runSuspendCatching {
            loadPage(
                page = FIRST_PAGE,
                params = requestParams,
                limit = batchSize,
            )
        }.fold(
            onSuccess = { result ->
                state.value = result.state
                result.batchResult
            },
            onFailure = { throwable -> BatchFetchResult.Error(throwable) },
        )
    }

    override suspend fun fetchNext(
        overrideRequestParams: EarnTokensListConfig?,
        lastResult: BatchFetchResult<List<EarnTokenWithCurrency>>,
    ): BatchFetchResult<List<EarnTokenWithCurrency>> {
        val currentState = state.value ?: return BatchFetchResult.Error(
            IllegalStateException("fetchFirst must be called"),
        )

        if (lastResult is BatchFetchResult.Success && lastResult.isLast && overrideRequestParams == null) {
            return BatchFetchResult.Error(EndOfPaginationException())
        }

        val params = overrideRequestParams ?: currentState.params
        val shouldReset = overrideRequestParams != null && overrideRequestParams != currentState.params
        val pageToLoad = if (shouldReset) FIRST_PAGE else currentState.nextPage

        return runSuspendCatching {
            loadPage(
                page = pageToLoad,
                params = params,
                limit = batchSize,
            )
        }.fold(
            onSuccess = { result ->
                state.value = result.state
                result.batchResult
            },
            onFailure = { throwable -> BatchFetchResult.Error(throwable) },
        )
    }

    private suspend fun loadPage(page: Int, params: EarnTokensListConfig, limit: Int): PageLoadResult {
        val distinctPage = distinctPages.startPage(isFirstPage = page == FIRST_PAGE)

        fun createEarnTokenWithCurrency(userWallet: UserWallet, dto: EarnResponse): EarnTokenWithCurrency? {
            val earnToken = EarnTokenConverter.convert(dto) ?: return null
            val cryptoCurrency = createCryptoCurrencyForEarnToken(
                cryptoCurrencyFactory = cryptoCurrencyFactory,
                userWallet = userWallet,
                earnToken = dto,
            )

            return cryptoCurrency?.let {
                EarnTokenWithCurrency(
                    earnToken = earnToken,
                    cryptoCurrency = cryptoCurrency,
                    networkName = Blockchain.fromNetworkId(dto.networkId)?.fullName.orEmpty(),
                )
            }
        }

        val userWallet = userWalletsListRepository.selectedUserWallet.value
        val isFirstPage = page == FIRST_PAGE

        val (response, firstPageVaultRows) = coroutineScope {
            val vaultRows = if (isFirstPage && userWallet != null) {
                async { vaultRowsLoader.load(params, userWallet) }
            } else {
                null
            }
            val response = tangemTechApi.getEarnTokens(
                isForEarn = params.isForEarn,
                page = page.toString(),
                limit = limit,
                type = params.type?.name?.lowercase(),
                networks = params.networks,
                apyType = apyType,
            ).getOrThrow()
            response to vaultRows?.await()
        }

        val isLast = response.meta.hasNext?.not() ?: (response.items.size < response.meta.limit)
        val pendingVaultRows = when {
            firstPageVaultRows != null -> firstPageVaultRows
            isFirstPage -> emptyList()
            else -> state.value?.pendingVaultRows.orEmpty()
        }

        val merged = if (userWallet == null) {
            EarnVaultRows.Merged(items = emptyList(), pending = emptyList())
        } else {
            EarnVaultRows.merge(
                items = response.items
                    .mapNotNull { dto -> createEarnTokenWithCurrency(userWallet, dto) }
                    .withVaultsIf(params.isVaultsIncluded),
                pending = pendingVaultRows,
                isLastPage = isLast,
            )
        }
        val items = distinctPage.distinct(merged.items)

        val batchResult = BatchFetchResult.Success(
            data = items,
            isEmpty = items.isEmpty(),
            isLast = isLast,
        )

        return PageLoadResult(
            batchResult = batchResult,
            state = EarnTokensPaginationState(
                nextPage = response.meta.page + 1,
                params = params,
                pendingVaultRows = merged.pending,
            ),
        )
    }

    private data class PageLoadResult(
        val batchResult: BatchFetchResult.Success<List<EarnTokenWithCurrency>>,
        val state: EarnTokensPaginationState,
    )

    private data class EarnTokensPaginationState(
        val nextPage: Int,
        val params: EarnTokensListConfig,
        val pendingVaultRows: List<EarnTokenWithCurrency>,
    )

    private data class RowKey(val tokenId: String, val networkId: String, val type: EarnType, val vaultId: String?)
}