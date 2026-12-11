# Swap Feature

Token-to-token exchange. Users pick FROM and TO tokens, get quotes from providers
(DEX/CEX), approve ERC-20 allowances if needed, and execute the swap.

## Module map

```
features/swap/
  api/      — Public contracts (SwapComponent, SwapFeatureToggles)
  impl/     — UI, SwapModel, navigation, DI, token-selection subfeature
  domain/   — SwapInteractor + domain models
    api/    — Domain interfaces (SwapRepository)
    models/ — SwapPair, SwapProvider, SwapState, …
    fee/    — Fee calculation (see Fee Architecture)
  data/     — Repository impls, Retrofit APIs, Moshi DTOs
```

**Package quirk:** API = `com.tangem.features.swap`, Impl = `com.tangem.feature.swap`
(singular `feature` — legacy inconsistency, follow it).

**Build / test:**
```bash
./gradlew :features:swap:impl:compileDebugKotlin
./gradlew :features:swap:domain:test
./gradlew :features:swap:impl:detekt
```

## Where to start reading

| Symbol | Role | Path |
|---|---|---|
| `SwapComponent` | API entry point; `Params(userWalletId, cryptoCurrency?, screenSource, currencyPosition, tangemPayInput, toCryptoCurrency?)` | `api/.../features/swap/SwapComponent.kt` |
| `DefaultSwapComponent` | Decompose component; creates `SwapModel`, owns the child stack + slots | `impl/.../feature/swap/DefaultSwapComponent.kt` |
| `SwapModel` | Central coordinator (~2100 lines). State holder + fee-selector bridge | `impl/.../feature/swap/model/SwapModel.kt` |
| `SwapProcessDataState` | Live domain state for the session (tokens, pairs, providers, `swapDataModel`, amount) | `impl/.../feature/swap/model/SwapProcessDataState.kt` |
| `StateBuilder` | Pure builder: `SwapProcessDataState` → `SwapStateHolder` (Compose UI state) | `impl/.../feature/swap/ui/StateBuilder.kt` |
| `SwapRoute` | Screens of the swap `childStack`, navigated by an `InnerRouter<SwapRoute>`; back goes through `onChildBack()` | `impl/.../feature/swap/router/SwapRoute.kt` |
| `SwapInteractor` | Domain API; `loadSwapFee` / `applySwapFee` are the unified fee entry points | `domain/.../feature/swap/domain/SwapInteractor.kt` |
| `SwapInteractorImpl` | ~28 deps; `findBestQuote` dispatches per-provider via `supervisorScope + async` | `domain/.../feature/swap/domain/SwapInteractorImpl.kt` |

`toCryptoCurrency` pre-selects the **TO** (receive) token, but only if it is already present in the user's
crypto portfolio — resolved by `InitialCurrenciesResolver` (matched by token identity / `isSameTokenAs`,
preferring the FROM account's instance). If the token isn't in the wallet, the TO slot stays empty. Used by
Send-with-Swap's "Swap token" notice when a pair is available only in the regular Swap flow.

`intentId` (set only by the MCP intent flow, `SwapFeatureEntry.intentId`) binds a swap session to an agent's exchange
intent. It is read from the immutable `params` and sent as `intentId` with every V1 `exchange-data` request: the DEX
quote-time prefetch (`findBestQuote`, repeated every `UPDATE_DELAY`) and the CEX call at confirm (`onSwap`). It is
never kept in `SwapProcessDataState`, and Send-with-Swap (`swap-v2`) does not send it.

`SwapModel` state worth knowing: `dataStateStateFlow` (reactive domain data) and
`uiState: SwapStateHolder` (Compose state); the inner `FeeSelectorRepository` wires the
send-v2 fee selector to `SwapInteractor.loadSwapFee`/`applySwapFee`.

## Navigation

```
SwapFeatureEntry → DefaultSwapComponent
  ├─ childStack(SwapRoute)
  │    ├─ Main        → SwapScreen
  │    ├─ Success     → SwapSuccessScreen
  │    └─ SelectToken → ChooseTokenComponent (FROM or TO bridge)
  ├─ flat  SlotNavigation<SwapBottomSheetRoute> → SwapBottomSheetComponent: ChooseProvider
  ├─ glass SlotNavigation<SwapBottomSheetRoute> → SwapBottomSheetComponent: GiveApproval | SelectApprovalType
  └─ SlotNavigation<FeeSelectorConfig>    → SwapFeeSelectorBlockComponent (inline)
```

Swap sheets are split into two slots by card material (`SwapBottomSheetRoute.isMaterial`): the flat provider
sheet and the glass approval sheets. Switching the card material inside one animating modal janks, so a glass sheet
is its own `TangemModal` above the flat one; the approve-type selector opens over the still-open provider list, and
closing it (`closeGlassSheet`) reveals the list again. Each slot holds one route, no inner stack. State is
Decompose-only: `SwapModel.openBottomSheet(route) { onOpened }` is a slot transformer (`current ?: route`), so a tap
on an already open slot changes nothing and skips its side effects; `dismissFlatSheet` resumes polling,
`dismissGlassSheet` reloads quotes after a dismissed GiveApproval. Each sheet renders its
`ComposableModularContentComponent` in `ui/SwapBottomSheet.kt`.
The fee selector is NOT part of this sheet: the fee block stays legacy and opens its own sheet, also from
inside GiveApproval.

`TangemModal` sizes its card from `minIntrinsicHeight`: route contents must not contain a `SubcomposeLayout`
(lazy lists, `BoxWithConstraints`, scaffolds, `EllipsisText`). GiveApproval's legacy fee row (it uses
`EllipsisText`) is wrapped in `modalHeightFromMeasure()` (`core/ui/ds2/modal`) in `ApprovalModalContent.kt` for that
reason.

Sheet contents are DS3 (`colors3`/`typography3`): the provider list (`ui/ChooseProviderBottomSheet.kt`,
`ProviderSheetItem` — the main screen keeps the old `ProviderItem`) and both approval sheets
(`ApprovalModalContent.kt` in features/approval, used only by the modular `Content`/`Footer` path; staking's
`BottomSheet()` keeps the legacy content).

Injected factories on `DefaultSwapComponent`: `SwapFeeSelectorBlockComponent.Factory`,
`SwapBottomSheetComponent.Factory`, `ChooseTokenComponent.Factory`.

Token selection: tapping FROM/TO pushes `SwapRoute.SelectToken(isFromDirection)`; the
`ChooseTokenComponent` returns its result over a `ChooseTokenBridge` Channel
(`onCurrencyChosen` → `onTokenSelect`). Swap execution: `onSwapClick()` → (approval sheet if
needed) → on success `SwapRoute.Success`.

## Token selection subfeature (`impl/choosetoken/`)

Self-contained. `ChooseTokenComponent` (with `ChooseTokenModel`) communicates via
`ChooseTokenBridge` (Channel-based: `onCurrencyChosen`, `onClose`). `Settings` is `SwapFrom`
(no market block) vs `SwapTo` (with market block). Result type `ChooseTokenResult` carries
`CryptoCurrencyStatus`, `AccountStatus`, `UserWallet`.

## Fee Architecture

Single unified entry: `SwapInteractor.loadSwapFee()` → strategy calculator → `SwapFee`
carrier; `applySwapFee()` patches the loaded quote without re-fetching.

```
loadSwapFee()
  ├─ DEX/DEX_BRIDGE → DexSwapFeeCalculator.calculate() → DexFeeResult
  │     ├─ Solana: TransactionData.Compiled (NO gas bump)
  │     └─ EVM:    Uncompiled + patchEthGasLimitForSwap(DEX=112%)
  │           ├─ yield-module swap (calculateYield, native fee of calculateYieldGasless): YIELD=140%
  │           └─ fallback GetEthSpecificFeeUseCase on IllegalStateException
  └─ CEX → CexSwapFeeCalculator.calculate() → CexFeeResult
        ├─ feeToken == null → EstimateFeeForGaslessTxUseCase (no bump)
        ├─ feeToken Token   → EstimateFeeForTokenUseCase     (no bump)
        └─ feeToken Coin    → EstimateFeeUseCase + patchEthGasLimitForSwap(SEND=105%)
        (a native fee of a yield-active token gets YIELD=140% instead of SEND)

SwapFeeFactory.from(...) → SwapFee   (the single fee carrier downstream)
applySwapFee(state, fee) → patches QuotesLoadedState.balanceStatus / currencyCheck / validationResult
```

Fee types (all under `domain/fee/` unless noted) — open the file for fields:
`SwapFee` (`domain/models/ui/`, the carrier), `FeeBucket` (`domain/models/ui/`,
`SLOW/MARKET/FAST/SUGGESTED/CUSTOM` + `toAnalyticsName()`), `TransactionFeeResult` (sealed:
`Loaded` native / `LoadedExtended` gasless+token), `DexFeeResult`, `CexFeeResult`,
`DexSwapFeeCalculator`, `CexSwapFeeCalculator`, `SwapFeeFactory`, `PatchEthGasLimitForSwap`.

**Fee selector wiring** (`SwapModel.FeeSelectorRepository`, implements
`SwapFeeSelectorBlockComponent.ModelRepositoryExtended`): `loadFeeExtended`/`loadFee` call
`loadSwapFee`; `onResult(FeeSelectorUM)` calls `applySwapFee` on `Content` and updates
`dataState.lastLoadedSwapStates`. `getSelectedSwapFee()` reconstructs a `SwapFee` from the
selector's current `Content` state. `FeeItem.toFeeBucket()` maps UI → bucket.

**`otherNativeFee` (DEX bridge only):** `ExpressTransactionModel.DEX.otherNativeFeeWei`
(present only for `DEX_BRIDGE`) → converted in `DexSwapFeeCalculator` → `SwapFee.otherNativeFee`.
`applySwapFee` checks balance against `fee.amount.value + otherNativeFee`;
`resolveOtherNativeFee()` re-reads it from `dataState.swapDataModel.transaction`.

## Max fee coverage (`AND_20016_SWAP_MAX_FEE_COVERAGE_ENABLED`)

`SwapFeatureToggles.isMaxFeeCoverageEnabled`. When the entered amount plus a fee paid from the same balance exceeds the
balance, the swap is re-quoted for a cut amount, so the quote matches what is sent. The field keeps showing the entered
amount. The cut depends on `QuotesLoadedState.quoteFlow`, the flow `loadSwapFee` prices the fee with:

- **CexLike** (CEX, a quote with `txType = SEND`, or a yield-module send, i.e. a DEX `transfer` of a yield-active
  token): exactly balance − fee, as in Send.
- **DexLike**: `maxFeeCoverageAmount` (`domain/swap`). The quote is kept while it fits beside the fee; otherwise it is
  cut to balance − fee − fee/5. The headroom is there because DEX gas moves on every reload. On rent networks (Solana)
  there is no headroom: Max drains to zero, and a quote is kept only if its change is zero or at least the exemption.

With the toggle off, CEX gets `FeeAdjustedAmount` but is quoted for the entered amount, and DEX is not covered. A yield-module send is then judged as DEX too (`balanceFlow` in `SwapInteractorImpl`): its call data is fixed at quote time, and only the re-quote can cut it.

| Piece | Where | Rule |
|---|---|---|
| Cut amount | `SwapInteractorImpl.computeBalanceStatus` | `Included` is judged on the **entered** amount (`applySwapFee(enteredAmount)`). CexLike: exactly balance − fee, as in Send; DexLike: `feeCoveredAmount` → `maxFeeCoverageAmount`. Both round down to the token's decimals |
| Requested amount | `SwapProcessDataState.feeAdjustedRequest` / `requestAmount` | The cut amount, valid only for its `SlippageQuoteKey` (pair + entered amount). `withFeeAdjustedRequestFor` ignores a quote whose from-amount isn't the requested one |
| Re-quote | `SwapModel.requoteIfFeeAdjustedAmountChanged` | Runs after every `applySwapFee`, on a quote tick and on fee selector `onResult`, in both directions. The first tick asks only the selected provider (`firstTickProviders`, `withLastStatesOf` keeps the rest); if its quote is unusable, the rest are quoted in the same tick, since their kept quotes are for the previous amount. Skipped while the fee sheet is open. A CEX-like re-quote doesn't reload the fee (`updateFeeBlock = false`): the fee doesn't depend on the quote and would only move the cut and re-quote again |
| Reset to entered | `SwapModel.resetFeeAdjustedRequestIfAny` | Runs on a provider pick, an approve-type change, or a fee sheet closed with a different fee. `startLoadingQuotes` also drops a request for another pair or amount, like a custom slippage, so it never comes back when they do |
| Fee / send amount | `FeeSelectorRepository.loadFee` / `loadFeeExtended`, `performSwap` | `feeAmount`: CexLike estimates the fee for the entered amount, as in Send; DexLike for the quoted amount its swap data was built for. An integrated approval is sized the same way. `onSwap` sends `requestAmount` |
| Banner | `SwapNotificationsFactory.feeCoverageNotification` | CexLike: the actual cut (entered − adjusted) in token and fiat; at Max it equals the fee block. DexLike: the fee, since the cut includes headroom |
| Error at a cut amount | `SwapModel.errorBalanceStatus`, `SwapProcessDataState.feeAdjustedAmountFor` | A quote error (e.g. below the minimum) for the cut amount is shown as `FeeAdjustedAmount`, so the banner explains the cut beside the error. The quote error carries no flow, so `FeeAdjustedRequest.quoteFlow` keeps the flow that cut it. A 2250 whose minimum the entered amount meets (`isMinimumMissedByFeeCut`) gets the "balance after the network fee" subtitle instead of "change the amount" |
| Stale quote | `SwapModel.requoteIfFeeAdjustedAmountChanged` | A quote for an amount no longer requested isn't rendered while its re-quote is on its way: a repeated fee selector `onResult` would flash its notices and enable the swap |
| Provider fallback | `SwapModel.selectProvider` → `SwapProviderResolver.fallback` | A provider with a loaded quote before one whose quote failed. With the toggle off: `preferAvailable(...).keys.first()` |

`restartQuotesKeepingFeeSelector` re-quotes without setting the fee selector to `Loading`. `Loading` carries no fee
token, so a gasless token the user picked would be lost. Only the swap button is disabled until the new quote.

## Key domain models

`SwapState` (sealed, `domain/models/ui/SwapState.kt`): `QuotesLoadedState`, `Transfer`,
`EmptyAmountState`, `SwapError`. `QuotesLoadedState` carries `preparedSwapConfigState`
(balance/fee checks), `permissionState`, `swapDataModel`, `currencyCheck`, `validationResult`,
`swapProvider`. Other types — open the file: `SwapProvider` (has `type: ExchangeProviderType`
= DEX/CEX/DEX_BRIDGE), `SwapPairLeast`, `SwapDataModel` (`transaction: ExpressTransactionModel`
sealed DEX/CEX, `domain/models/domain/`), `SwapAmount`, `TokenSwapInfo`.

Transfers: `SwapTransferInteractor` handles same-wallet same-currency moves —
`shouldTransferInsteadOfSwap` → `SwapState.Transfer` (no quote, no fee).

## DI modules (where bindings live)

| Module | Provides |
|---|---|
| `SwapFeatureModule` | `SwapComponent.Factory`, `SwapFeatureToggles` |
| `SwapModelModule` / `SwapEntryModule` / `ChooseTokenModule` | Models into the model map + their factories |
| `SwapDomainModule` | `DexSwapFeeCalculator`, `CexSwapFeeCalculator`, the three qualified `PatchEthGasLimitForSwap` |
| `SwapDomainBindModule` | `SwapInteractor`/`SwapTransferInteractor` → impls |

Three `PatchEthGasLimitForSwap` instances are distinguished by `@SwapDexGasLimit` (112%),
`@SwapSendGasLimit` (105%) and `@SwapYieldGasLimit` (140%, `INCREASE_GAS_LIMIT_FOR_SUPPLY`) — qualifiers in
`domain/di/SwapFeeQualifiers.kt`.

## UI & analytics

UI under `impl/.../feature/swap/ui/`: `SwapScreen` (main), `SwapSuccessScreen`,
`SwapScreenContent` (ConstraintLayout card positioning), `TransactionCard`. Cards pass
`TokenSelectionDirection.FROM`/`.TO` to `onSelectTokenClick`.

Analytics: `SwapEvents` sealed hierarchy (`impl/.../analytics/SwapEvents.kt`). Fee tier name
comes from `FeeBucket.toAnalyticsName()` (`Min/Normal/Max/Suggested/Custom`) → `AnalyticsParam.FeeType.fromString(...)`.

## Testing

Domain tests: JUnit 5 + MockK + Truth. Base `SwapInteractorImplTestBase` wires all ~30 deps
as relaxed mocks, exposes `sut` lazily, and holds builders (`buildSwapCurrencyStatus`, …) —
extend it and stub only what you need. Test files mirror topics: `…LoadSwapFeeTest`,
`…ApplySwapFeeTest`, `…FindBestQuoteTest`, `…LoadDexSwapDataNoFeeTest`,
`fee/{Dex,Cex}SwapFeeCalculatorTest`, `fee/SwapFeeFactoryTest`, `fee/PatchEthGasLimitForSwapTest`,
`transfer/SwapTransferInteractorImplTest`, `impl/StateBuilder*Test`.

Max fee coverage: `SwapInteractorImplMaxFeeCoverageTest`, `SwapProcessDataStateFeeAdjustedRequestTest`, and
`SwapModelMaxFeeCoverageTest` (re-quote, fee reload after it, reset on fee change, the swapped amount, provider
fallback). Real swap states for impl tests come
from `SwapStateFixtures.kt` (`createSwapCurrencyStatus`, `createQuotesLoadedState`). Use those, not the mock builders
in `SwapModelTestBase`.

## Gotchas

**Fee state is transient on DEX.** `loadDexSwapDataNoFee` returns a `QuotesLoadedState` with
`feeState = NotEnough()` and `isBalanceEnough = false`. Real values are only set after the fee
selector resolves and `applySwapFee` runs. Do not check `preparedSwapConfigState.isBalanceEnough`
before the fee selector has emitted `FeeSelectorUM.Content`.

**`SwapFee` is not stored in `SwapProcessDataState`.** It is reconstructed from
`feeSelectorRepository.state.value` via `getSelectedSwapFee()` at each call site (swap execution,
analytics). `otherNativeFee` must be re-read from `dataState.swapDataModel.transaction` because
`FeeSelectorUM` does not carry it.

**DEX requires a pre-fetched `swapDataModel`.** `FeeSelectorRepository.loadFeeExtended` returns
`Left(UnknownError)` when `dataState.swapDataModel == null`. By design: `manageDex` only calls
`loadDexSwapDataNoFee` (which populates it) when allowance is OK and balance is sufficient. With
insufficient balance or pending approval, the fee selector will not load.

**Three `PatchEthGasLimitForSwap` instances, different percentages.** DEX 12%, CEX 5%, yield 40%, selected by
`@SwapDexGasLimit` / `@SwapSendGasLimit` / `@SwapYieldGasLimit`. A native-paid swap out of the yield module
withdraws from the lending protocol, so both calculators switch to the yield one for it; token-paid (gasless)
fees are never bumped. Passing the wrong qualifier is a silent bug — no compile-time check.

**`Fee.Ethereum.TokenCurrency` throws.** `PatchEthGasLimitForSwap.increaseEthGasLimitInNeeded`
calls `error("handle in [REDACTED_TASK_KEY]")` for `TokenCurrency`. This path must not be reached in
production (issue tracked, not yet resolved).

**Solana DEX fee is not patched.** `DexSwapFeeCalculator` skips `patchEthGasLimitForSwap` on
Solana paths. Also: a compiled tx exceeding `SOLANA_TRANSACTION_SIZE_THRESHOLD_BYTES` on a
`UserWallet.Cold` raises `ExpressDataError.TooLargeSolanaTransactionError`.

**`TransactionFeeResult` is not a data class.** `Loaded` / `LoadedExtended` are regular classes,
so structural equality does not hold — use `is`-checks + field comparison in tests.

**Don't reference the removed fee API.** The unified API is `loadSwapFee` / `applySwapFee`. The
old `loadFeeForSwapTransaction` overloads, `loadFeeForDex`, `getFeeForCex`, and
`FeeType.getNameForAnalytics()` were removed — do not reintroduce them in new code or tests.

**Transfer mode vs swap mode.** `shouldTransferInsteadOfSwap` returns `true` for same-wallet
same-currency pairs → UI shows `SwapState.Transfer`, not `QuotesLoadedState`, and no fee selector.