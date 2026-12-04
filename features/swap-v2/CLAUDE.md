# Swap V2 / Send-with-Swap Feature

This module implements **Send-with-Swap (SvS)**: a send transaction where the sent token is swapped
(CEX) to a different *receive* token at a *destination address* in one flow. The user picks a receive
token, enters amounts (with Fixed/Float rate), enters a destination address (+ memo for memo-networks),
reviews on Confirm, and sends.

> There is **no standalone token↔token swap UI** in this module — that lives in `features/swap/`
> (see `features/swap/CLAUDE.md`). swap-v2 is the redesigned **send-with-swap** flow plus its shared
> amount/provider/notifications subscreens, built on the **send-v2** subcomponents.

## Module Structure

```
features/swap-v2/
  api/   — com.tangem.features.swap.v2.api
           SendWithSwapComponent (+ Params/Factory),
           SwapAmountUpdateTrigger, subcomponents/, choosetoken/
  impl/  — com.tangem.features.swap.v2.impl   (android-library + Hilt/kapt)
           sendviaswap/   — SvS flow root, model, routes, confirm/, success/, analytics/
           amount/        — swap amount screen (model, transformers, converters, entity, ui)
           chooseprovider/— provider selector bottom sheet
           choosetoken/   — receive-token / network selection
           notifications/ — swap-specific notifications (price impact, express errors)
           common/        — ConfirmData, SwapAlertFactory, SwapUtils, entities (ConfirmUM, SwapQuoteUM)
           di/            — Hilt modules
```

**Package naming:** API = `com.tangem.features.swap.v2.api`, Impl = `com.tangem.features.swap.v2.impl`.
Consistent `.v2` segment (unlike the legacy `features/swap` which uses `feature.swap` for impl).

**Build commands:**
```bash
./gradlew :features:swap-v2:impl:compileDebugKotlin
./gradlew :features:swap-v2:api:compileDebugKotlin
./gradlew :features:swap-v2:impl:testDebugUnitTest
./gradlew :features:swap-v2:impl:detekt
```

## The SvS Flow (sendviaswap/)

### Entry: SendWithSwapComponent (api) / DefaultSendWithSwapComponent (impl)
- `SendWithSwapComponent.Params`: `userWalletId`, `currency` (the **FROM** token), `callback`.
- `DefaultSendWithSwapComponent` (`impl/.../sendviaswap/DefaultSendWithSwapComponent.kt`) owns an inner
  `StackNavigation<SendWithSwapRoute>` + `InnerRouter`, creates `SendWithSwapModel` via
  `getOrCreateModel`, and a `childStack` rendering Amount/Destination/Confirm/Success.

### Routes: SendWithSwapRoute
`impl/.../sendviaswap/SendWithSwapRoute.kt` — sealed `Route`, every entry has `isEditMode: Boolean`:
- `Amount(isEditMode)` — implements `SwapAmountRoute`
- `Destination(isEditMode)` — implements send-v2 `DestinationRoute`
- `Confirm` (object, `isEditMode = false`)
- `Success` (object, `isEditMode = false`)

`isEditMode` distinguishes the **linear** forward flow (`Amount → Destination → Confirm`) from
**re-editing** a step *from Confirm* (`showEditAmount`/`showEditDestination` push the step with
`isEditMode = true`; `onNextClick` then **pops** back to Confirm instead of advancing).

### Parent model: SendWithSwapModel
`impl/.../sendviaswap/model/SendWithSwapModel.kt`. `@ModelScoped`. Implements three child callbacks
(`SwapAmountComponent.ModelCallback`, `SendDestinationComponent.ModelCallback`,
`SendWithSwapConfirmComponent.ModelCallback`). Holds the **aggregate** state:
- `uiState: StateFlow<SendWithSwapUM>` — `{ amountUM, destinationUM, feeSelectorUM, confirmUM, navigationUM }`
- `primaryCryptoCurrencyStatusFlow`, `primaryFeePaidCurrencyStatusFlow`, `accountFlow`,
  `isAccountModeFlow`, `isBalanceHiddenFlow` — read-only sources passed down to children as params.

Child→parent merge callbacks:
- `onAmountResult(amountUM)` → `uiState.copy(amountUM = …)`
- `onDestinationResult(destinationUM)` → `uiState.copy(destinationUM = …)`
- `onResult(sendWithSwapUM)` → `uiState.value = …` (full replace; used by Confirm to publish its full
  state back up)
- `onNavigationResult(navigationUM)` → drives the shared footer button/app-bar.

### childStack subscription = the state-sync mechanism (READ THIS)
`DefaultSendWithSwapComponent.init { childStack.subscribe(CREATE_DESTROY) { stack → … } }`:
on every active-child change it **pushes the parent's current snapshot into the newly-active child**:
```kotlin
val isReturnedFromEdit = editReturnTracker.onRouteActivated(stack.active.configuration)  // synchronous!
componentScope.launch {
  when (active) {
    is SwapAmountComponent       -> active.updateState(uiState.value.amountUM)
    is SendDestinationComponent  -> active.updateState(uiState.value.destinationUM)   // screen
    is SendWithSwapConfirmComponent -> {
        if (isReturnedFromEdit) active.updateEditedState(uiState.value)               // ← gated!
        active.updateDestinationState(uiState.value.destinationUM)                    // [REDACTED_TASK_KEY] bypass
    }
  }
}
```
The gate must be true exactly when returning to a *reused* Confirm from an edit step — the Confirm route
itself has `isEditMode = false`, so the check reads the **previous** route via `EditReturnTracker`
(`features/send/api/.../navigation/EditReturnTracker.kt`, shared with Send and NFT Send). Gating on the
*new* active configuration instead made the re-push unreachable and Confirm kept stale amounts ([REDACTED_TASK_KEY]).
In the linear flow Confirm is re-created fresh from `params.sendWithSwapUM`, so no re-push is needed.

### Confirm: SendWithSwapConfirmComponent / SendWithSwapConfirmModel
`impl/.../sendviaswap/confirm/`. The Confirm screen embeds **read-only blocks** reused from send-v2:
- `SwapAmountBlockComponent` (swap-v2)
- `SendDestinationBlockComponent` (send-v2) — shows address + memo, click → `showEditDestination`
- `FeeSelectorBlockComponent` (send-v2)
- `SendNotificationsComponent` (send-v2) + `SwapNotificationsComponent` (swap-v2)

`SendWithSwapConfirmModel`:
- `uiState: StateFlow<SendWithSwapUM>` seeded from `params.sendWithSwapUM`.
- `confirmData: ConfirmData` (computed) — extracts `enteredFromAmount/enteredToAmount`,
  `enteredDestination`, `enteredMemo`, `fee`, statuses, quote, rateType, amountType, priceImpact from
  `uiState`; this is what the transaction + notifications are built from.
- `onFeeResult/onAmountResult/onDestinationResult` — block callbacks copy into `uiState`.
- `updateEditedState(sendWithSwapUM)` — the edit-return re-push; copies ONLY the parent-owned fields
  (`amountUM`, `destinationUM`). Confirm-local `confirmUM`/`feeSelectorUM` must never be overwritten
  from the parent (a full replace kills `blockClickEnableFlow` — parent's `confirmUM` is `Empty`).
- Forwards every amount-block result to the parent (`callback.onAmountResult`), so the parent's `amountUM`
  stays current for the re-pushes on navigation. The whole state is published only **after a successful
  send** (`callback.onResult(uiState.value)`); other confirm-local changes (fee selection, confirmUM) live
  only in this model.
- Sending: `SwapTransactionSender` (CEX only; DEX/DEX_BRIDGE/ONRAMP rejected). Success →
  `SendWithSwapConfirmSentStateTransformer` + `router.replaceAll(Success)`.

### Success: SendWithSwapSuccessComponent
`impl/.../sendviaswap/success/` — renders `ConfirmUM.Success` (tx date, explorer url, provider, swap data).

## Amount screen (amount/)

- `SwapAmountComponent` / `SwapAmountModel` (`amount/model/SwapAmountModel.kt`, ~big orchestrator).
- State `SwapAmountUM` (`amount/entity/SwapAmountUM.kt`): `Empty(swapDirection)` | `Content` with
  `primaryAmount`/`secondaryAmount` fields, `primary/secondaryCryptoCurrencyStatus`,
  `swapRateType: ExpressRateType` (Fixed|Float), `swapQuotes`, `selectedQuote: SwapQuoteUM`, `priceImpact`.
- Quotes are loaded periodically via a task scheduler and through `GetSwapQuoteUseCase`.
- Transformers (`amount/model/transformers/`): `SwapAmountValueChangeTransformer`,
  `SwapAmountSelectQuoteTransformer`, `SwapAmountSetQuotesTransformer`,
  `SwapAmountChangeAmountTypeTransformer`, `SwapAmount{Reduce*,Max,Paste,…}Transformer`, applied via
  `uiState.transformerUpdate(…)`.
- **Fixed vs Float:** `SwapAmountType.To` must use `ExpressRateType.Fixed` (the float API can't target a
  to-amount); `SwapAmountType.From` uses `Float`. Provider filtering checks
  `provider.rateTypes.contains(rateType)` before requesting a quote.

## Max fee coverage (`AND_16208_SEND_WITH_SWAP_FEE_FOR_SENT_AMOUNT_ENABLED`)

`SendWithSwapFeatureToggles.isFeeForSentAmountEnabled`. The send-via-swap side of swap's max fee coverage. SvS is
CEX-only, so every rule here is swap's **CEX-like** one (`features/swap/CLAUDE.md`, "Max fee coverage"); change
them together. With the toggle off, the CEX send keeps cutting the amount by the fee but quotes the entered amount.

| Piece | Where | Rule (same as swap CEX-like) |
|---|---|---|
| Cut amount | `ConfirmData.feeAdjustedFromAmount` | The entered From amount while it fits beside a fee paid from the same balance, else exactly balance − reduceBy − fee (`FeeCalculationUtils.checkAndCalculateSubtractedAmount`), rounded down to the token's decimals. No headroom, no rent rule: those are DEX rules. `null` for a To amount |
| Requested amount | `SwapAmountUM.FeeAdjustedQuote` / `feeAdjustedQuoteAmount` | The cut, valid only for its `FeeAdjustedQuoteKey` (From, To, entered amount). `SwapAmountModel.loadQuotes` drops one for another key, so it can't come back when the pair and amount do |
| Re-quote | `SendWithSwapConfirmModel.requoteIfFeeAdjustedAmountChanged` → `SwapAmountReduceTrigger.triggerFeeAdjustedQuote` | On every fee result, in both directions. Only the Confirm amount block (`AmountBlockParams`) re-quotes, silently, keeping the chosen provider and the fee selector (Loading would drop a gasless fee token). Like swap's CEX-like re-quote it doesn't reload the fee (`isFeeReloaded = false`): the fee is for the entered amount, and on EVM every estimate moves the gas, so a reload would move the cut and re-quote forever. The next quote tick reloads it, and an amount edit returning to Confirm sets the fee selector to Loading and reloads it (`updateEditedState`), like the reduce notifications. Only the latest availability refresh is kept (`JobHolder`), so an older fee's answer can't overwrite a newer one. A stopped block (Confirm under an edit screen) only records the request and quotes it on its `onStart` tick, and `updateState` cancels a load in flight: Confirm's fee still reloads behind an edit screen (the reload trigger is a singleton), and a quote landing on the edited state would overwrite the entered amount |
| Send blocked | `SendWithSwapConfirmModel.primaryButtonUM` | Disabled until the selected quote's `fromAmount` is the requested amount (`ConfirmData.requestedFromAmount`) and that is the cut (`isFeeAdjustedQuotePending`). The re-quote decision compares with the requested amount, so a re-quote in flight isn't asked for again. A tap re-checks availability first (`sendTransaction`); a second tap during the check is ignored (`sendJobHolder`), a pending cut re-quotes instead of sending, and the send reads `confirmData` after the check |
| Field | `SwapAmountSelectQuoteTransformer` | Keeps the entered amount while a fee-adjusted quote is active |
| Fee / send amount | `loadFee` / `loadFeeExtended`, `SwapTransactionSender.getFromSwapDataAmount` | The fee is estimated for the **entered** amount, as in Send. The CEX exchange-data asks for the cut |
| Banner | send-v2 `addFeeCoverageNotification` | entered − sent: the actual cut, which at Max equals the fee |
| Timing events | `sendviaswap/analytics/SendWithSwapFlowAnalyticsTracker` | `[Token / Send] Send With Swap Amount Ready` (Confirm opened or amount edited → the quote is for the amount the fee leaves room for, i.e. Send enabled; requotes, reduced, duration) and `Send With Swap Fee Loaded`, a copy of swap's tracker; sent only with the toggle on. No Fee Sent: Express returns no gas for a CEX. `[Swap] Express Call` for these calls follows this toggle (`ExpressCallAnalyticsTracker.Flow.SEND_WITH_SWAP`) |

## Choose provider / token, Notifications

- `chooseprovider/` — `SwapChooseProviderComponent`/`Model`, bottom-sheet provider list (converters
  `SwapProviderListItemConverter`, `SwapProviderStateConverter`).
- `choosetoken/` — receive-token + network selection (`SwapChooseTokenNetworkModel`, transformers).
- `notifications/` — `SwapNotificationsComponent`/`Model`, driven by `SwapNotificationsUpdateTrigger`/
  `…Listener`; produces price-impact / express-error / destination-tag-required notifications.

## Reused send-v2 subcomponents (API boundary)

SvS consumes these `features/send-v2/api` contracts (impl injected via DI):
- `SendDestinationComponent.Factory` — the navigable **address/memo screen**.
- `SendDestinationBlockComponent.Factory` — the **read-only block** on Confirm.
- `FeeSelectorBlockComponent.Factory` + `FeeSelectorReloadTrigger`.
- `SendNotificationsComponent.Factory` + `SendNotificationsUpdateTrigger`/`…Listener`.
- Entities: `DestinationUM`, `FeeSelectorUM`, `NavigationUM`, `PredefinedValues`.

The shared destination model is **`features/send-v2/.../subcomponents/destination/model/SendDestinationModel.kt`**.
Its `updateState(destinationUM)` does `if (Content && isInitialized) _uiState.value = destinationUM`
(StateFlow dedups equal values). `saveResult()` (push to the parent callback) runs on Next, on
auto-next, and **on back only when `!route.isEditMode`**.

## DI modules (di/ and per-subpackage di/)

| Module | Scope | Provides |
|---|---|---|
| `SendWithSwapModule` | Singleton + Model | `SendWithSwapComponent.Factory`, `SendWithSwapModel` |
| `SwapAmountModule` | Singleton + Model | `SwapAmountModel`, `SwapAmountUpdateTrigger/Listener`, `SwapAmountReduceTrigger/Listener` |
| `SendWithSwapConfirmModule` | Model | `SendWithSwapConfirmModel` |
| `SwapChooseProviderModule` | Model | `SwapChooseProviderModel` |
| `SwapChooseTokenModule` | Singleton + Model | choose-token factories/model |
| `SwapNotificationsModule` | Singleton + Model | `SwapNotificationsModel`, `SwapNotificationsUpdateTrigger/Listener` |

Toggles: `SendWithSwapFeatureToggles` (`impl/.../SendWithSwapFeatureToggles.kt`) is an internal `@Inject` class with
no binding.

## Analytics

- `SendWithSwapAnalyticEvents` (`sendviaswap/analytics/`) — `ConfirmationScreenOpened`,
  `AmountScreenOpened`, `TransactionScreenOpened`, `OnSendClick`, `NoticeFixedRate/FloatRate`,
  `Error{InsufficientBalance,MinAmount,MaxAmount,ExpressQuote}`, `HighPriceImpact`, `TradeTooLarge`;
  category = `CommonSendAnalyticEvents.SEND_CATEGORY`. `ExpressRateType.toAnalyticsRateType()` maps rate.
- `SwapAmountAnalyticEvents` + `SwapAmountAnalyticsSender` (`amount/analytics/`) — provider selector events.

## State-management patterns & gotchas

- **Transformer pattern:** `uiState.transformerUpdate(SomeTransformer(...))`; transformers early-return
  `prevState` if not the expected subtype (`as? Content ?: return prevState`).
- **Three+ StateFlows hold the destination at once.** The memo/address lives in: the navigable
  Destination **screen** model (#A), the parent `SendWithSwapModel.uiState.destinationUM` (#B), the
  `SendWithSwapConfirmModel.uiState.destinationUM` (#C), and the Confirm-embedded destination **block**
  model (#D, what Confirm actually displays). They are synced by **snapshot copies** (`updateState`,
  `onResult`, `onDestinationResult`) over `StateFlow.value =` (which **dedups by `equals`**), plus the
  block's self-feeding `init { uiState.onEach { onResult(it) } }`. This is fragile — see [REDACTED_TASK_KEY]
  ("floating memo": an edit on #A intermittently fails to reach #D). Prefer a single source of truth
  when touching this area; do **not** assume an `updateState` re-push actually emits (equal value = no-op).
- **Edit-mode back does not persist.** Leaving an edit step via the back arrow / system back skips
  `saveResult()` (`SendDestinationModel.configDestinationNavigation`, `if (!route.isEditMode)`), so the
  parent keeps the pre-edit value. The footer "Continue"/"Next" button always persists. This is shared
  by regular Send + NFT Send + SvS.
- **The Confirm re-push gate reads the *previous* route.** The reused-Confirm `updateState` in the
  childStack subscription is gated on `EditReturnTracker.onRouteActivated(...)` (send api), which reports
  whether the route active *before* the new one was an edit route. Gating on the new active
  configuration (`Confirm.isEditMode` — always `false`) silently disables the re-push ([REDACTED_TASK_KEY]).
  The tracker must be called synchronously in the subscribe callback, not inside a launched coroutine.
- **CEX-only.** `SwapTransactionSender` rejects DEX/DEX_BRIDGE/ONRAMP. Destination address for CEX is
  only known after exchange-data, so confirm notifications pass `destinationAddress = null` for the
  send-notifications path.

## Testing

JUnit 5 + MockK + Turbine + Truth (see project `.claude/rules/unit-testing.md`). Feature-model tests
build the heavy graph with relaxed mocks and a single `StandardTestDispatcher`; drive with
`advanceUntilIdle()` and `model.onDestroy()`. For SvS state-sync regressions, prefer parent-model
(`SendWithSwapModel`) tests asserting that an edit propagated through `onDestinationResult` is the value
that `uiState.destinationUM` ends up holding across an edit→confirm round trip.