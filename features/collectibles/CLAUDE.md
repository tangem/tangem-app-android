# Collectibles Feature

Gacha packs from Collector Crypt. Users land on an onboarding screen, optionally watch a stories
explainer, then browse a paginated catalogue of packs ("gacha machines") filtered by category and
search, open a pack's details — its odds, its metadata and the collectibles in its prize pool — and buy
and open a pack: confirm order → pack throw → reveal video → reward card, then keep the card or sell it
back. The inventory (opened from main's collection widget), the activity log and withdrawal (a swap with
`AccountFlow.CollectiblesWithdraw`) are built; physical delivery is not.

> This is **not** `features/nft` / `domain/nft`, which is the unrelated NFT-collection feature.
> Collectibles owns its own vertical slice: `domain/collectibles`, `data/collectibles`, and the
> `collectibles` endpoints in `grow/datasource`.

**Baseline:** `develop` @ `64cd60ab09` plus [REDACTED_TASK_KEY] (pack opening), 2026-10-12.

Gated by `FeatureToggles.TWI_1640_COLLECTIBLES_PHASE_ONE_ENABLED`. The toggle is read only by
`DefaultCollectiblesFeatureToggles`; everything outside the feature (the feed tile, the account list
producer) consumes it via `CollectiblesFeatureToggles`.

## Module map

```
features/collectibles/
  api/    — CollectiblesEntryComponent, CollectiblesFeatureToggles
  impl/
    common/ui/      — CollectiblesStatus (inline error/empty), CollectiblesLoadMoreEffect, CollectiblesBottomSheet,
                      CollectiblesPackImage
    common/ui/rewardcard/ — the card in its case, shared by packopening and nftdetails: RewardCase, CardFaces
                      (tap flip, glare), CardTiltState (hold tilt and its springs), CardGestures (tap vs hold),
                      CardSlab, CardChoreography, RewardCardTiming, state/RewardCardAccent
    di/             — Component, Model and FeatureToggles Hilt modules
    onboarding/     — First screen; marketing copy, FAQ, "Create Gacha account"
    stories/        — Slide-based explainer with a video per slide (see "Stories"), reachable again from the main menu
    main/           — Account chrome: balance, actions, pending pack banners, collection widget, context menu, the LazyColumn
    addfunds/       — "Add funds" sheet opened from main (swap from a Tangem wallet / receive from another)
    discovery/      — The packs catalogue: tabs, search, paginated pack rows
    machinedetails/ — One machine: hero, odds, pack facts, paginated prize pool, Turbo switch, pinned CTA footer
    packopening/    — Buy + open one pack: confirm order, pack throw, reveal video, reward card
    packopenfailed/ — "Failed to open pack": the terminal status screen that replaces the confirm order
    inventory/      — The user's cards, Buyback / Collection tabs and search over both (see "Inventory")
    nftdetails/     — One inventory or prize pool card in full: the case (common RewardCase, settled; tap flips, hold tilts), title, grading rows,
                      the buyback footer (see "Card details buyback"). Read by NFT address from the inventory cache (Owned),
                      else from the prize pool cache or the backend's metadata; an owned card's "Get physical delivery" only opens a
                      "coming soon" sheet linking to Collector Crypt
```

`packopening/` in detail:

```
packopening/
  CollectiblesPackOpeningComponent  — the route; bottom-sheet slot, system back handler, reports the app theme
  CollectiblesConfirmOrderBottomSheetConfig, sheet/CollectiblesConfirmOrderSheetComponent — PackUnopened / LowInventory / RefundOnTheWay / AutoBuyback
  PackOpeningConst                  — video and card-image timeouts
  model/CollectiblesPackOpeningModel
  model/converter/                  — CollectiblesPackOpeningConverter (order), CollectiblesRewardCardConverter
                                      (RewardCardUM from OpenedCollectiblePack)
  video/                            — PackRevealVideoPlayer, DefaultPackRevealVideoPlayer(+Factory): glue over
                                      `:core:media`'s OneShotVideoController and SoundClip
  video/source/                     — PackRevealAsset, PackRevealAssetCache (the engine's RemoteClipCache)
  ui/components/{confirmorder,packreveal,rewardcard (RewardCard screen layout + chrome)}, ui/preview, ui/state
```

**Package convention:** both sides use the **plural** `com.tangem.features.collectibles.*` — api is
`…collectibles.api`, impl is `…collectibles.impl`. (Unlike swap, there is no singular-`feature` legacy
quirk here.) Impl has no `res/`, no `AndroidManifest.xml` and no `androidTest/`; strings live in
`core/res`, tests under `src/test/kotlin/`.

**Build / test:**
```bash
./gradlew :features:collectibles:impl:compileDebugKotlin
./gradlew :features:collectibles:impl:testDebugUnitTest
./gradlew :features:collectibles:impl:detekt
```

## Where to start reading

| Symbol | Role | Path |
|---|---|---|
| `CollectiblesEntryComponent` | The public screen API; `Params` carry the wallet and which screen to start on | `api/.../collectibles/api/CollectiblesEntryComponent.kt` |
| `DefaultCollectiblesEntryComponent` | Owns the inner `childStack` + `InnerRouter` | `impl/.../impl/DefaultCollectiblesEntryComponent.kt` |
| `CollectiblesRoute` | The inner stack's `@Serializable` routes | `impl/.../impl/CollectiblesRoute.kt` |
| `CollectiblesBlockModel` | Outside this feature: settles the wallet and the start screen before pushing the route | `features/feed/impl/.../feed/components/v2/blocks/model/CollectiblesBlockModel.kt` |
| `CollectiblesMainComponent` | Hosts the screen, the add-funds/receive slot, and embeds discovery as `child(key = "discovery")` | `impl/.../impl/main/CollectiblesMainComponent.kt` |
| `CollectiblesDiscoveryModel` | Catalogue orchestration: categories, search debounce, pagination actions | `impl/.../impl/discovery/model/CollectiblesDiscoveryModel.kt` |
| `CollectiblesDiscoveryContentTransformer` | Pure `PaginationStatus` → `ContentUM` mapping; de-dup + row chunking | `impl/.../discovery/model/transformer/…Transformer.kt` |
| `CollectiblesDiscoveryUM` | Tabs, `ContentUM` (Loading/Content/Error/Empty), hoisted `TangemSearch.State` | `impl/.../discovery/ui/state/CollectiblesDiscoveryUM.kt` |
| `CollectiblesMachineDetailsModel` | One machine plus its prize-pool pagination; holds the Turbo flag | `impl/.../machinedetails/model/CollectiblesMachineDetailsModel.kt` |
| `CollectiblesPackOpeningModel` | Runs the purchase, picks full vs short reveal, drives the `Stage` | `impl/.../packopening/model/CollectiblesPackOpeningModel.kt` |
| `CollectiblesPackOpeningScreen` | Layers confirm order / reveal video / reward card by `Stage` | `impl/.../packopening/ui/CollectiblesPackOpeningScreen.kt` |
| `DefaultPackRevealVideoPlayer` | `OneShotVideoController` (video) + `SoundClip` (skip sound) from `:core:media`; trips the card reveal | `impl/.../packopening/video/DefaultPackRevealVideoPlayer.kt` |
| `CardChoreography` / `RewardCardTiming` | Pure maths for the card's grow / turn / settle; `Default` and `Skipped` timings; JVM-tested | `impl/.../common/ui/rewardcard/CardChoreography.kt` |
| `OpenCollectiblePackUseCase` | Buy → pay on chain → await payment → open; emits `OpenPackStep` | `domain/collectibles/.../usecase/OpenCollectiblePackUseCase.kt` |
| `CollectiblesMainList` | The single `LazyColumn`; header + discovery's items + filler | `impl/.../main/ui/components/CollectiblesMainList.kt` |
| `CollectiblesMainUM` | Screen chrome only — balance, actions, collection, menu | `impl/.../main/ui/state/CollectiblesMainUM.kt` |

## Navigation

```
CollectiblesFeatureEntry(userWalletId, startRoute) → DefaultCollectiblesEntryComponent  (childStack "collectiblesStack")
  ├─ CollectiblesRoute.Onboarding(userWalletId) → CollectiblesOnboardingComponent → CollectiblesOnboardingModel
  │     account ready → router.replaceAll(Main(id), Stories)   [Stories pushed on top of Main]
  ├─ CollectiblesRoute.Stories                  → CollectiblesStoriesComponent    → CollectiblesStoriesModel
  │     last-slide continue / close → router.pop() → lands on Main
  ├─ CollectiblesRoute.Main(userWalletId)       → CollectiblesMainComponent       → CollectiblesMainModel
  │     menu "How it works" → router.push(Stories)
  │     collection widget → router.push(Inventory)
  │     slot: TopUp (CollectiblesAddFundsComponent) / Receive (TokenReceiveComponent)
  │           / PaymentInProgress (CollectiblesPaymentInProgressSheetComponent)
  │           / PackUnopened (CollectiblesPackUnopenedSheetComponent)
  │     "Open pack" on a banner or the unopened sheet → router.push(ConfirmOrder(machineId, turbo, reopenTxId))
  │     "From Tangem wallet" → SwapFeatureEntry(accountFlow = CollectiblesTopUp)   [root router]
  │     embedded child (NOT a stack or slot entry): child(key = "discovery")
  │         → CollectiblesDiscoveryComponent → CollectiblesDiscoveryModel
  │             pack tap → Params.onPackClick → main: a pending pack's sheet, or router.push(MachineDetails(externalId))
  ├─ CollectiblesRoute.MachineDetails(externalId) → CollectiblesMachineDetailsComponent → CollectiblesMachineDetailsModel
  │     slot: TurboInfo sheet
  │     "Open for N USDC" → router.push(ConfirmOrder(externalId, isTurboEnabled))
  │     prize tap → router.push(NftDetails(nftAddress, NotOwned))
  └─ CollectiblesRoute.ConfirmOrder(externalId, isTurboEnabled)
        → CollectiblesPackOpeningComponent → CollectiblesPackOpeningModel
        confirm order → throw → video → card, all inside the one route
        slot: PackUnopened(txId) / LowInventory / RefundOnTheWay / AutoBuyback(amount, price) sheets
        RefundOnTheWay: close, scrim tap and back → router.popTo(Main(id))
        "Enable Turbo" → router.pop(); "Explore packs" → router.popTo(Main(id))
        AutoBuyback: "Open again", close, scrim tap and back → router.pop() to MachineDetails
        "Keep card" / a completed "Sell back" → router.pop() to MachineDetails
        OpenPackStep.Failed.OpenFailed(txId) → router.replaceCurrent(PackOpenFailed(txId))
  ├─ CollectiblesRoute.Inventory → CollectiblesInventoryComponent → CollectiblesInventoryModel (modal, close → router.pop())
  │     card tap → router.push(NftDetails(nftAddress, Owned))
  ├─ CollectiblesRoute.NftDetails(nftAddress, ownership) → CollectiblesNftDetailsComponent → CollectiblesNftDetailsModel (back → router.pop(); close → router.popTo(Main(id)))
  └─ CollectiblesRoute.PackOpenFailed(txId) → CollectiblesPackOpenFailedComponent → CollectiblesPackOpenFailedModel
        terminal: close and system back → router.popTo(Main(id)); "Get assistance" → UsedeskFeatureEntry (see Get assistance)
```

**The feature decides nothing about where it opens** — the caller does, and the route says so:
`CollectiblesFeatureEntry(userWalletId, startRoute)` with `CollectiblesStartRoute` (`Onboarding` / `Main`, in
`api/.../CollectiblesStartRoute.kt`). `DefaultCollectiblesEntryComponent` maps it to the
stack's `initialConfiguration` in one `when`; there is no gate and no loader route.

**The wallet and the start screen are decided by `GetCollectiblesEntryUseCase` (`domain/collectibles`) and
shown by the feed.** The use case takes every unlocked multi-currency wallet that can hold the owner key
(`CollectiblesOwnerDeriver.canDeriveOwner`: HD firmware and a Solana seed key; `isEligible`) and drops those whose
account waits for the address sync (`MissedDerivation`): none left → `None`, one eligible wallet → `Open`, several →
`ChooseWallet`; a preferred wallet that can be entered is opened without a choice. `Open` starts on onboarding
when the account is `NotOnboarded`, on main otherwise. `CollectiblesBlockModel` (`features/feed/impl`, hosted by
`CollectiblesBlockComponent` inside `FeedTopBlocksComponent`) runs it on a tap and shows the
`PortfolioSelectorComponent` sheet in the block's own slot for `ChooseWallet`, then runs it again with the
picked wallet. The region is not checked here — onboarding and main do it.

Why there and not here: `CollectiblesFeatureEntry` is a full-screen entry of the root stack, and `Children`
draws only the active child, so a modal sheet raised inside this feature scrims an empty screen.

**All Services opens the onboarding with no wallet** — `CollectiblesChooseWalletFeatureEntry(source)` starts on
`Onboarding(userWalletId = null)`, on every entry, account or not. "Create account" (a plain tap button: no
wallet, nothing signed yet) raises the `PortfolioSelectorComponent` in the onboarding's own slot — here it sits over
the onboarding, not an empty screen. Unlocked multi-currency wallets are enabled except `MissedDerivation`;
`isAccountCreated` puts an "Added" badge. Once its status is read (never on `Loading`), an added wallet → `replaceAll(Main(id))`; any other runs the usual
creation for it. The screens above Main take the wallet from the Main below them (`activeWalletId` in
`DefaultCollectiblesEntryComponent`), never from the entry. Other features gate their entry point on
`CollectiblesFeatureToggles.isCollectiblesEnabled`.

Reached from three places: the feed tile (shown only while some `isEligible` wallet is not `MissedDerivation`, so locked-only or single-currency users never see it; visibility from `CollectiblesFeatureToggles.isCollectiblesEnabled`
via `CollectiblesBlockModel.isVisible`); the `tangem://collectibles[?user_wallet_id=…]` deeplink
(`impl/deeplink/CollectiblesDeepLinkHandler`, enabled by the same toggle), which pops to the wallet screen, runs the same use
case and pushes the route — for `ChooseWallet` it first asks `PortfolioSelectorRequester`
(`features/common-features`), whose sheet the root component hosts over any screen; and the wallet screen's account row, whose click goes through
`DefaultWalletRouter.openCollectibles` with `startRoute = Main`. The row is one of the wallet's account rows
(`TokensListItemUM2.Collectibles` in `features/wallet`), placed by the account order the user sets in the wallet
settings; a new collectibles record is stored first, right below the app-only Tangem Pay and Predictions blocks.

Inner navigation is an `InnerRouter<CollectiblesRoute>` — routes of that type go to the inner stack,
everything else falls through to the parent `Router`. `onChildBack()` reads
`if (stack.value.backStack.isEmpty()) router.pop() else stackNavigation.pop()`, so back from the first
inner screen leaves the feature entirely. Bottom sheets are per-screen `childSlot`s (main, machine details,
pack opening), each with `handleBackButton = false`.

**Discovery is not a screen.** `CollectiblesDiscoveryComponent` implements
`ComposableListContentComponent<CollectiblesDiscoveryUM>` (`fun LazyListScope.content(uiState, modifier)`),
so it contributes items into `CollectiblesMainList`'s `LazyColumn` rather than rendering its own. It also
exposes `tabScrollState` (shared with the host's pinned overlay) and `onLoadMore()`.

## Discovery: pagination, filtering, search

Pagination uses `core/pagination`'s `BatchFlow` — **not** the `FlowProducer`/supplier pattern used
elsewhere in the app. The model owns a `MutableSharedFlow<CollectibleGachaMachinesBatchAction>` and hands
it to the use case inside a `CollectibleGachaMachinesBatchingContext`; the resulting
`machinesBatchFlow.state` is the single source of catalogue state.

```
CollectiblesDiscoveryModel
  actionsFlow (replay = 1) ──► GetCollectibleGachaMachinesBatchFlowUseCase(context) ──► BatchFlow.state
        ▲                                                                                    │
        │ BatchAction.Reload(categoryId, search)  — category tap, debounced query, retry      │
        │ BatchAction.LoadMore()                  — onLoadMore() while Paginating             ▼
        └──────────────────────────────────  CollectiblesDiscoveryContentTransformer ──► ContentUM
```

Category and search are **server-side** filters carried in `CollectibleGachaMachinesListConfig`; each
change reloads from page one. The query is debounced 500 ms, `trim()`med, and blank collapses to `null`.

`PaginationStatus` → `ContentUM`, as the transformer maps it:

| Status | Result |
|---|---|
| `None`, `InitialLoading` | `Loading` — unless the previous state was `Content`, then `Content(isReloading = true)` |
| `InitialLoadingError` | `Error(message, onReloadClick)` |
| `NextBatchLoading` | `Content(isLoadingNextPage = true)` |
| `Paginating`, `EndOfPagination` | `Content(isLoadingNextPage = false)` |

Any status with no machines after flattening yields `Empty`. Rows are `chunked(2)` into `PackRowUM`s keyed
by their first pack's id.

The backend pages with a body-level keyset `cursor`, which is why `data/collectibles` carries a custom
`CollectibleGachaMachinesBatchFetcher` instead of the stock `CursorBatchFetcher` (the latter derives the
cursor from the last item) and signals exhaustion with `BatchFetchResult.Error(EndOfPaginationException())`.

## Stories

The "How it works" story is the feature's own: texts from `collectibles_stories_*`, Next on slides 1–4, Browse packs
on the last one, which holds its last frame. The S3 clips (`stories/video/CollectiblesStoriesVideos`) play through
`CollectiblesStoryVideoPlayer` (deprecated stopgap, modelled on stories-v2's `StoryVideoPlayer`): one ExoPlayer and
one `SurfaceView` for the whole story, the clips as one playlist, so a slide change is a seek onto a buffered item and
the previous frame stays until the next one replaces it — no black frame. Each clip pauses on its last frame
(`pauseAtEndOfMediaItems`); the progress bar pages the slides and waits while the clip buffers; a hold or the
background pauses both. A failed clip leaves the slide without video.

The clips live in their own `DiskRemoteClipCache` (`collectibles-stories/`, `@CollectiblesStoriesClip`).
`CollectiblesStoriesPreloader` downloads them on the app scope from the `init` of onboarding and main; onboarding
opens the story over Main only if every clip is already on disk (`isReady`), otherwise the story waits for the menu.
Stories v2 (`:features:stories-v2`) is the intended home once its contract has per-slide actions, next/close targets
and a hold end behaviour.

## Pending packs

`GetCollectiblePendingPacksUseCase` reads `GET /collectible/active-txs` (the user's purchases short of a final
status, oldest 20 first) and maps each to a `CollectiblePendingPack`: `PaymentInProgress` (created …
waiting-for-payment), `ReadyToOpen` (pack-purchased), `OpenFailed` (pack-opening-error) or `Refunding`
(pack-opening-error with `packOpeningErrorCode` 3999, a placeholder shared with the `/open-pack` refund code in
`CollectiblesErrorCodes`). It re-reads every 5 s only while a payment is in progress, and drops the dismissed
`OpenFailed` / `Refunding` ids (`CollectiblesDismissedTxRepository`, the latest 100 in a DataStore).

The main model collects it from `onScreenResumed` to `onScreenPaused`, so returning from the confirm order asks again.
Each pack is a `TangemMessageBanner` in the header, the backend's order; two or more go into a pager with dots.
`PaymentInProgress` and `ReadyToOpen` block a new spin: a pack tap opens their sheet instead of the machine.
`ConfirmOrder(reopenTxId = …)` starts `OpenPackRequest.Reopen` as soon as the screen opens.

## Get assistance

The main menu item, the `OpenFailed` pending-pack banner and the "Failed to open pack" screen open the Usedesk chat
through `CollectiblesSupportChatRouteFactory`: source `Collectibles`, which Usedesk maps to field 245 = `Packs` and
to `SupportChatTopic.PACKS`. The banner and the failed screen also pass the failed `txId` as `subject`.

When the user attaches logs, `CollectiblesSupportChatInfoProvider` (`domain/collectibles/support`, bound in
`data/collectibles/di/CollectiblesSupportChatModule`) adds the Packs block to `infoLogs.txt`: account state, vault
and USDC token account, the failed `txId` as it came, and every cached `active-txs` purchase. Ids go in full,
support looks purchases up by `txId`. The buyback (sent, failed) and purchase ids reach `log.txt` through
`TangemLogger.i(…, shouldSanitize = false)`, as the sanitizer masks hex ids.

## Pack opening

`CollectiblesPackOpeningModel` loads the machine (from memory when opened from the catalogue), watches the
vault balance via `CollectiblesAccountStatusSupplier`, and on approve runs
`OpenCollectiblePackUseCase(userWallet, OpenPackRequest.Buy(externalId, isTurboEnabled))`. The use case
emits `Generating → Confirming → Opening → Opened(pack)`, `AutoBuybacked(amount)` when Turbo mode sold the card
back (the `/status` or `/open-pack` answer is `auto-buybacked` with an `autoBuyback.toAmount`; once `/status` says
so, `/open-pack` is skipped), or an `OpenPackStep.Failed`:
`LowInventory` / `PackUnopened(txId)` open a sheet (`PackUnopened` retries with `OpenPackRequest.Reopen`),
`AutoBuybacked` opens the payout sheet instead of a card, `OpenFailed` (also `/status` `pack-opening-error`) replaces
the route with `PackOpenFailed`,
`Refunded` and `Refunding` (`/open-pack` code 3999, a placeholder until the backend names it) open the
"Your refund is on the way" sheet, everything else is a snackbar.

**Retry until the gacha says no.** A payment not confirmed in 100 s or a failed `/open-pack` (network, 5xx, 3015)
gives `PackUnopened`, on `Buy` and on `Reopen` alike, so the "Pack unopened" sheet comes back as often as the user
retries. An expired purchase and `/open-pack` codes 3009 / 3010
(`CollectibleException.PackOpeningRefused`, mapped by `CollectiblesErrorResolver`) give `OpenFailed` at once. A
repeat `/open-pack` on an already opened pack is safe: the backend answers from its own state. A failed
`purchase-tx-sent` report is not fatal — the gacha finds the payment by its memo.

The UI beat is `CollectiblesPackOpeningUM.Stage` — `Order → Launching → Reveal → Reward`:

1. On `Opened` the model waits for the reveal video (`readiness != Loading`, at most
   `PackOpeningConst.VIDEO_READY_TIMEOUT_MS`), then sets `Launching` with `isFullReveal = Ready`; a full
   reveal also calls `player.start()`.
2. When the throw (`PackLaunchMotion`) finishes: full reveal → `Reveal` (or straight to `Reward` if the
   card reveal was already reached); short version → `Reward` plus `playSkipSound()`.
3. The player's `onCardRevealReached` moves `Reveal → Reward`.
4. A tap during `Reveal` calls `player.skipToReveal()` (seek to `skipToMs`, mute the video, play the short
   sound; `false` once the burst has begun). On success the card uses `RewardCardTiming.Skipped`.

**Reveal media come from the backend.** `MachineDTO.openPackMedia` (`videoLight`, `videoDark`,
`skipAnimationAudio`) → `CollectibleGachaMachine.RevealAssets` (`lightVideoUrl`, `darkVideoUrl`,
`skipAudioUrl`); without `openPackMedia` the machine has no `RevealAssets`, the player gets `null` and goes
`Failed`, and the short version runs. No audio focus is taken, so other audio neither pauses the video
nor is paused by it. The screen's `onPause`/`onResume` pause the video and carry on from the same frame.
The component reports `LocalIsInDarkTheme` through `onThemeChanged`, and the model preloads the matching
video while still on `Order`; a theme change there reloads it. Remote URLs are downloaded in full into
`PackRevealAssetCache` (a 256 MB LRU media3 `SimpleCache` in `pack-reveal/`) before playback, so the reveal
never buffers.

### Sell back

The reward card's "Sell back" sells the won card for the backend's instant buyback price.

- **Availability is polled in the model.** On `OpenPackStep.Opened` (before the throw, so it runs alongside
  the video) the model starts a `SingleTaskScheduler` + `PeriodicTask` that calls
  `GetCollectibleBuybackOfferUseCase` (one request) at once and then every 5 s. It is state-driven like the
  expected-value polling in `CollectiblesMachineDetailsModel`: it runs while there is no offer
  (`BuybackState.Unavailable`, the initial state) and the screen is resumed
  (`lifecycle.subscribe(onResume, onPause)` in the component), with no deadline. The button starts as a
  disabled "Buyback unavailable" and stays so on `buybackAvailable = false` or a failed check; an offer turns
  it on and stops the polling for good (`isBuybackOfferPollingAllowed`), so a later `Unavailable` does not
  restart it. Whether "not available" can ever change is still open with Collector Crypt.
  Availability comes from `/buyback/available` alone, for every machine.
- **The sale is `BuybackCollectibleUseCase`**: `buyback-data` with `fromAddress = owner` (it holds the card)
  and `toAddress = vault` (`getVaultAddress`, so the payout shows in the collectibles balance) →
  `GachaVaultRepository.sendWithOwnerSignature` (the backend's base64 transaction signed as is with the owner
  key) → `buyback-tx-sent` → 5 polls of `/buyback/status` every 2 s. It is `suspend` and returns
  `Either<BuybackError, Unit>`: `confirmed` → right; `expired` or no `confirmed` in 10 s → `NotConfirmed`. There
  are no intermediate steps, the button only spins; the snackbar's amount comes from the offer.
- **Only success leaves the screen** (snackbar + `router.pop()`). `Cancelled` / `CardRefused` re-enable the
  button silently; `Unexpected` re-enables it with `unexpected_error_description` ("…contact support"). Any
  `buyback-data` failure is `Unexpected`, whatever its code: per the analysts' diagram the button stays
  available. A message over the card's 930 B (`GachaVaultError.TransactionTooLarge`) counts as `Unexpected` too.
- **`NotConfirmed` does not re-offer at once.** The sale may still land, so after "Something went wrong" the
  button keeps spinning while one `/buyback/available` request decides (`recheckBuybackOffer`): an offer makes it
  `Available`, anything else `Unavailable`; the polling stays off, as an offer already came.
  A retry is safe: while the first sale is live, a second `buyback-data` for the same NFT returns the very same
  transaction, which the network rejects as already processed. The fee payer is Collector Crypt's wallet, never
  the owner.
- While the sale runs back, close and "Keep card" are ignored (`isBuybackRunning()`): leaving would cancel
  `modelScope` and the tx hash might never reach the backend. "Keep card" is disabled only then
  (`RevealUM.isKeepCardEnabled`), not while the offer is being checked.

`BuybackState` (`Unavailable` / `Available` / `InProgress`, `impl/common/buyback`) is UI-side state, shared with the card details;
`CollectiblesSellBackButtonConverter` turns it into `SellBackButtonUM` (text, `isEnabled`, `isLoading`), which lives
in `RevealUM`, not in `RewardCardUM`, because it changes while the card is on screen.

## Card details buyback

`CollectiblesNftDetailsModel` follows the reward card's "Sell back" rules, with two deliberate differences: a sold card
is removed from the inventory before the snackbar and pop, so the inventory below never shows it; and a `NotConfirmed`
recheck that fails on the network keeps the offer, where pack opening hides it.

## Inventory

`DefaultCollectiblesInventoryRepository` (`data/collectibles`) keeps the inventory in its own
`CollectiblesInventoryStore` (DataStore `collectibles_inventory`); `NFTRepository` is not used.

- **Cards** come from `WalletManagersFacade.getNFTCollections` on the collectibles owner network (Moralis). They are
  stored as `NFTAssetDto`, the raw metadata, and read into `CollectibleNft` on every read, so a change in how the
  attributes are parsed needs no cache reset. The metadata has no back face: `backImageUrl` stays `null`.
  `Insured Value` is taken as whole USD; this is an assumption the backend has not confirmed.
- **Buyback offers** come from `POST /api/v1/buyback/available/bulk`, at most 100 NFTs per request.
- A refresh writes the cards and their offers in one `store()`, so a card never shows up without its offer, and
  replaces the wallet's whole inventory. Refreshes of one wallet run one at a time.
- `remove(nftAddress)` takes the same per-wallet lock as `refresh`, so a refresh that read the card before the sale
  cannot write it back after the removal; a sale outlasts a refresh, so the wait is short.
- `observe` emits the store only: `null` until the first successful refresh. A failed refresh changes nothing there and
  is reported by `refresh` alone; `CollectiblesInventoryModel` shows it as the error state while nothing is stored, and
  as a snackbar over stored cards.
- `CollectiblesUserWalletDataCleaner` clears the wallet's inventory on wallet deletion.

Collection and the non-buyback part of search go by card name (`cardName`, else `name`), as agreed with the analyst
in place of INVENTORY-010: neither Moralis (MplCore `blockNumberMinted` is `null`) nor the backend carry the purchase
time.

## Region (geoblock)

`GET /api/v1/geoblock` decides by the request's IP. `GetCollectiblesRegionStatusUseCase(userWalletId, skipCache)`
returns a `CollectiblesRegionStatus` (`domain/collectibles/models`): `Allowed`, `Restricted(countryCode)`, the code
being the backend's `countryCode` (blank → `null`), or `Unknown` when the check got no answer. Packs treat `Unknown`
as allowed (product decision, [REDACTED_TASK_KEY]). The last verdict is one for every wallet, kept in memory by
`CollectiblesRegionStore` and served by `DefaultCollectiblesRepository.getRegionStatus` under a mutex; a failed
request keeps the known verdict.

- **Onboarding's "Create account".** `CollectiblesOnboardingModel` asks with `skipCache = true` on every tap, under
  the button's own loader, and creates the account only in an allowed region. An existing account is entered from
  anywhere.
- **Main** asks with `skipCache = true` on open and on pull-to-refresh and shows the warning banner on `Restricted`;
  on `Unknown` it follows `lastKnown` (the verdict cached in this process) and leaves the banner as it was when there is none.
- **Add funds, "Open for …" (machine details) and Sell back (reward card)** ask with the cache.

Every gate passes the status to `handleRegionStatus` (`impl/common/ui/CollectiblesRegionRestrictionsSheet.kt`): `Restricted` calls `onRestricted`; `Allowed`
and `Unknown` let the action run. `onRestricted` opens a
`RegionRestricted(countryCode)` config in the screen's own sheet slot (onboarding, main, machine details, confirm
order, card details), which draws `CollectiblesRegionRestrictionsSheet`. The banner and the sheet share
`regionRestrictionDescription`: the country's display name from `CountryNames.resolveDisplayName`
(`collectibles_region_restrictions_description_region`), or `collectibles_region_restrictions_subtitle` when there is
no code or the platform cannot name it. The sheet is not a `ModalMessage`: those are drawn by the root
`EventMessageEffect` outside the modal host, as an opaque dialog window without glass. Withdrawal, opening an already
bought pack and the catalogue are never gated.

## Domain & data

```
domain/collectibles/models/  — CollectibleGachaMachine (+ Odds/Stock/TierRanges/RevealAssets), categories,
                               CollectibleNft (one card model for the prize pool, metadata and inventory),
                               CollectibleRarity, CollectibleTransaction
                               (purchase tx, tx state/status, OpenedCollectiblePack), OpenPackRequest/Step,
                               CollectibleBuyback (offer, tx, status), BuybackError,
                               CollectibleGachaMachinesPage/Batch/ListConfig, CollectiblesError
domain/collectibles/         — CollectiblesRepository, CollectiblesAccountRepository, GachaVaultRepository,
                               account status supplier/fetcher/producer, session key, owner deriver,
                               9 use cases, the Batch* typealiases
data/collectibles/           — DefaultCollectiblesRepository, batch fetchers, converters, CollectiblesMachineStore,
                               account store/producer/cleaner, gacha vault, session key
grow/datasource/collectibles — CollectiblesApi (Retrofit), CollectiblesAuthProvider, request/response DTOs
                               (kotlinx.serialization)
```

The catalogue/machine use cases return `Either<CollectiblesError, T>` via `runSuspendCatching`, except the
two `Get…BatchFlowUseCase`s, which are non-suspend and return the flow directly.
`CreateOrReactivateCollectiblesAccountUseCase` / `CloseCollectiblesVaultUseCase` return
`Either<CollectiblesAccountError, Unit>`, `BuybackCollectibleUseCase` returns `Either<BuybackError, Unit>`;
`OpenCollectiblePackUseCase` returns `Flow<OpenPackStep>` and never throws.

Use cases are plain classes with an `@Inject` constructor — there is **no** `CollectiblesDomainModule`
anywhere, so that annotation is the whole wiring. A use case without it cannot be injected.

**Request headers.** `session-id` is a config-level header on *every* collectibles endpoint —
`Collectibles` (`grow/datasource/config/`) puts `ProviderSuspend(collectiblesAuthProvider::getSessionId)`
into its header map. The id is one UUID per process (`DefaultCollectiblesAuthProvider` is provided
`@Singleton` in `GrowDatasourceModule`). Every endpoint is also annotated `@RequiresSessionAuth`
(`libs/auth`). `user-id` is a per-method Retrofit `@Header` carrying `UserWalletId.stringValue` on
`generatePurchaseTx`, `purchaseTxSent`, `getTxStatus`, `openPack`, the four
`buyback/*` endpoints and `getGeoblock`. Adding a header to
the config requires updating `CollectiblesConfigTest`, which asserts the exact header set per environment.

## DI modules

| Module | Scope | Provides |
|---|---|---|
| `CollectiblesComponentModule` | `SingletonComponent` | `CollectiblesEntryComponent.Factory`, `CollectiblesDiscoveryComponent.Factory`, `PackRevealVideoPlayer.Factory` |
| `CollectiblesModelModule` | **`ModelComponent`** | All models `@IntoMap @ClassKey` into the model map read by `getOrCreateModel()` |
| `CollectiblesFeatureTogglesModule` | `SingletonComponent` | `CollectiblesFeatureToggles` |
| `CollectiblesDataModule` (in `data/collectibles/`) | `SingletonComponent` | Repositories, owner deriver, account store/supplier/fetcher, machine store, wallet data cleaner |
| `CollectiblesSessionKeyModule` (in `data/collectibles/`) | `SingletonComponent` | `CollectiblesSessionKey` |

The onboarding, stories, main, machine-details and pack-opening components are **not** bound in
`CollectiblesComponentModule` — their nested `@AssistedFactory interface Factory` types are generated by
Hilt and injected directly. Sheet components (`CollectiblesAddFundsComponent`,
`CollectiblesConfirmOrderSheetComponent`, the Turbo info sheet) are constructed by hand in their host.

## Testing

JUnit 5 + MockK + Truth + Turbine via `testImplementation(projects.test.core)`, plus `test.mock`,
`common.test` and `core.error`, already declared — new model/converter tests need no `build.gradle.kts`
change. See `.claude/rules/unit-testing.md` for the project-wide conventions.

Models are constructed **directly** — `Model` is a plain abstract class whose only abstract member is
`dispatchers`, so there is no Decompose runtime, no Hilt and no `AppComponentContext` in a model test.
Tests use the shared `TestScope.createTestingCoroutineDispatcherProvider()` from `:test:core` and call
`model.onDestroy()` to cancel `modelScope`.

Reference tests in this feature: `CollectiblesDiscoveryContentTransformerTest` (parameterized status
table), `CollectiblesDiscoveryModelTest` (fake `BatchFlow` + captured `BatchingContext`),
`CollectiblesPackOpeningModelTest` (relaxed `PackRevealVideoPlayer` mock, captured `Listener` to fire the
card reveal), `DefaultPackRevealVideoPlayerTest` (mocked engine controller and sound clip; the playback
rules themselves are tested in `:core:media`), and the root-level `MachineFactory.kt`
for the all-arguments-defaulted fixtures (machines, categories, NFTs, `createOpenedPack`).

## Gotchas

**The main screen's balance is real; the collection widget shows no count.** The balance comes from
`CollectiblesAccountStatusSupplier` + `GetSelectedAppCurrencyUseCase`, mapped by `CollectiblesBalanceConverter`;
an unread vault shows a dash rather than a zero. The collection widget has fixed copy and opens the inventory: counting
the cards would cost a request on every open of the account.
The amount is the vault's USDC, read by listing the token accounts the vault PDA owns and picking the mint the
program config names; the SOL on the vault owner key is not part of it.

**`actionsFlow` needs `replay = 1`.** The first `Reload` is emitted while pagination is still subscribing;
a shared flow without a replay cache silently drops what it cannot deliver yet, and the catalogue never
loads.

**The categories are a precondition, not a decoration.** `reloadMachines()` sits *inside* the `onRight`
block in `loadCategories()`: a categories failure hides the tabs and puts the screen into `ContentUM.Error`
without requesting a single pack. They carry `totalMachinesQuantity`, which tells an empty catalogue from an
unreachable one and drives `hasSearchableCatalogue` (the search field's visibility), so a screen without them
cannot be rendered honestly. `reload()` retries them, and the catalogue follows on success.

**The transformer must `distinctBy(id)`.** The keyset cursor pages over a shifting order, so a machine that
moved between two page requests arrives in two batches. Duplicate lazy-list keys crash the list.

**`None`/`InitialLoading` over existing `Content` keeps the rows.** It sets `isReloading = true` instead of
emptying the list, because Compose discards a `LazyListState`'s scroll position outright once the first
visible index no longer exists.

**Search activation swaps to a second `LazyListState`.** `rememberSearchEntry` seeds a saveable list state from
the main one's `firstVisibleItemIndex/Offset`; the hidden leading blocks are still emitted at zero height
so indices keep their meaning. Changing what the header emits means revisiting that arithmetic.

**`getMachine` is served from memory when it can be.** The catalogue endpoint returns a complete machine per
list entry, so `DefaultCollectiblesRepository` writes every page into `CollectiblesMachineStore` (an in-memory
`RuntimeSharedStore` keyed by `externalId`) and `getMachine(skipCache = false)` reads it — a pack opened from
the catalogue paints without a round trip. Do not reach for `CacheRegistry` here — its time-based expiry
is globally disabled, so `skipCache = false` would degenerate to fetch-once-per-process.

**A prize opens its details from memory too, but only for the last machine.** Every prize pool page goes into
`CollectiblesMachineNftStore`; a first page, or a page of another machine, replaces what was there, because the
pool is live inventory that shrinks with every spin; `getPrizePoolNft` reads it. `GetCollectibleNftDetailsUseCase`
picks the cache by `CollectibleNftOwnership` — the inventory (with the buyback offer) for `Owned`, that prize pool
store for `NotOwned` — and falls back to `GET /nft-metadata/{nftAddress}` (`getNftMetadata`, any NFT, no rarity),
so a card just won or a screen restored after process death still opens; an `Owned` card read that way also asks
`GET /buyback/available` for its offer and opens without one if that fails. `CollectiblesNftDtoConverter` reads the gacha
API's card straight into `CollectibleNft`, the inventory's card model, so the prize pool, the metadata and the
inventory share one type. A card that cannot be loaded either way shows a snackbar and closes the screen.

**The prize pool and the inventory draw one tile.** `CollectiblesNftTile` (`impl/common/ui`) is the slab with the
grade badge, the name and a second line; the inventory passes its buyback timer as `endBadge`.

**The prize pool and the catalogue both page by a body-level cursor.** `CollectibleGachaMachineNftsBatchFetcher`
mirrors `CollectibleGachaMachinesBatchFetcher`: the response's `nextCursor` feeds the next request, and a page
without one ends the pagination.

**Card names follow one rule everywhere.** `CollectibleCardNameFormatter` (`impl/common/formatter`) builds
`{year} #{serial} {card name}` and `{grading company} {grade} • {insured value}` for the reward card, the
auto-buyback sheet, the prize pool and the card details.

**The rarity ladder is `common`/`uncommon`/`rare`/`epic`, one vocabulary from the wire to the pixel.**
`CollectibleRarity` (`domain/collectibles/models`) names it; `MachineDTO`'s nested odds/stock/tierRanges
DTOs use the same four keys, and `CollectiblesMachineTiersConverter` keys its `TIERS` table on the enum.
`epic` is the only optional tier — a machine without it renders three odds cards instead of four, which
is what the `mapNotNull` in that converter is for. Do not reintroduce a tier whose field name and rendered
label disagree.

**The opening flow is one route.** `CollectiblesRoute.ConfirmOrder` covers the confirm screen, the video
and the revealed card, because the pack is thrown off the confirm screen straight into the video
(`PackLaunchMotion`) and a route boundary would cut that animation in half. The model owns only the coarse
`Stage`; the per-frame choreography runs off `Animatable`s in the UI and the card reveal comes from the player, so
neither recomposes the screen every frame.

**The pack is thrown only once the card is known.** `launchPack` runs on `OpenPackStep.Opened`: an earlier
throw could not be taken back if the purchase then failed. While the purchase runs, back is hidden and
ignored, and stays ignored until the card is shown (`Stage.Reward`) — the component registers its own
`BackCallback`, since leaving would cancel the job and a paid pack with it.

**The card reveal comes off presented frames, with backstops.** `OneShotVideoController` (`:core:media`) reports
the cue from `setVideoFrameMetadataListener`, comparing each frame the decoder actually *presented* against
`cardRevealMs`, and hands it to the main thread. Do not add a `currentPosition` poll for the card reveal: it
advances on the timeline and would fire while a stalled picture was still frozen. The backstops are the end of
the video, a playback error and a stall: two seconds (`PackOpeningConst.VIDEO_STALL_TIMEOUT_MS`) without a new
frame while the screen is in front give way to the card with the skip sound. A paused video in the background never
counts as a stall. The reveal video carries its sound muxed in; `SoundClip` only plays the short skip/fallback sound,
and pauses with the video in the background.

**Card reveal and skip timings are not in the API.** The backend sends URLs only; `PackRevealAsset`
defaults to `cardRevealMs = 7_000` / `skipToMs = 6_100` for the current render. A re-rendered video needs those
updated, and `skipToMs` must land on a keyframe.

**The animation never gates the result.** Video not ready within the timeout, a blank URL, a download or
codec failure, or system animations off (`ANIMATOR_DURATION_SCALE == 0`, which also mutes the skip sound)
— every path falls back to the short version and ends on the card.

**Statuses are DTO enums.** `CollectibleTxResponse.CollectibleTxStatusDTO` (purchase) and
`BuybackStatusResponse.BuybackStatusDTO` name the wire values with `@SerialName`; an unknown one is coerced to
`UNKNOWN` by `NetworkJsonFactory` (`coerceInputValues`), and the converters map enum to enum with a `when`.

**A card signs at most 930 B of message.** `sendWithOwnerSignature` checks the size before the tap on a card
wallet (`GachaVaultError.TransactionTooLarge`); `SendLargeSolanaTransactionUseCase` cannot help, it rebuilds
the transaction and would break the backend's blockhash and other signatures.

**A sheet's dismissal arrives twice.** `TangemModal` calls `onDismissRequest` again at the end of its collapse
after a button has already closed the slot. A dismissal that navigates (Pack unopened, Refund on the way, Auto
buyback) goes through `whileShown` in `CollectiblesConfirmOrderSheetComponent`, which drops the late call once the
sheet component is destroyed; without it "Open pack" closed the confirm order in the middle of the reopen.

**Trust `/buyback/status`, not the send.** Blink, the first Solana provider, sends with `skipPreflight = true`,
so a transaction that fails on chain can still look sent.

The buyback copy is localized:
`collectibles_open_pack_buyback_unavailable` (the disabled button) and `collectibles_open_pack_sell_back_success`.

**A few strings are still literals.** Most copy is in `core/res` (`collectibles_*`), but some
`stringReference("…")` literals remain (menu, add funds, status, the snackbars above).
New strings go through the `lokalise-strings` skill.

**The `"all"` tab id is synthesized.** `CollectiblesDiscoveryTabsConverter` prepends an "All cards" tab with
id `"all"` that reports `null` as the category. A backend category with that literal id would collide as a
lazy-list key.