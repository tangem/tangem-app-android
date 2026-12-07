# Polymarket — feature

Rules of "Predictions" that the code does not make evident. Before adding a screen that can sign, prompt or move
funds, read the invariants in `domain/polymarket/CLAUDE.md`.

## Toggles

- `TWI_1700_POLYMARKET_PHASE_TWO_ENABLED` (`isPolymarketPhaseTwoEnabled`) gates the rest of D2: abbreviated
  outcome labels on the feed cards and the generic event screen, the subcategory row and See all on Main,
  the price animation, the network choice on Add funds. A category browsed by subcategories (crypto with
  Up/Down on) shows its subcategories and opens its screen without it.
- `TWI_1880_POLYMARKET_SPORTS_ENABLED` (`isPolymarketSportsEnabled`) alone switches live sports on the feed and
  the category screen and in search: the scores socket, the score cards and live quotes of live events. The
  match screen opens per sport (`isMatchScreenEnabled`): `TWI_1882_POLYMARKET_SOCCER_MATCH_ENABLED`
  for soccer, `TWI_1882_POLYMARKET_AMERICAN_FOOTBALL_MATCH_ENABLED` for american football. It shows the BFF's
  own labels. No sports toggle needs phase two or another one, as on iOS: with its match toggle off a score
  card opens the generic event screen. Scores and the match screen have their own rules:
  `.claude/rules/polymarket/sports.md`.
- Whatever the toggle, gate the data subscriptions as well as the UI: a hidden component must not leave its
  socket or polling running. With a toggle off its part keeps the D1 REST presentation and the outcome click
  targets. Test both values at each integration boundary; reusable data and socket code may stay
  flag-independent and cold.
- `TWI_1996_POLYMARKET_CRYPTO_UP_DOWN_ENABLED` alone switches the crypto Up/Down event screen with its price
  stream and quotes, as on iOS. An event is Up/Down by its `cryptoWindow`, never by `eventType`, which is
  `crypto` for every crypto event.
- `TWI_1881_POLYMARKET_FAST_ORDERS_ENABLED` (`isPolymarketFastOrdersEnabled`) picks the order flow and gates
  session keys.
- The feed's Predictions block is gated by Amplitude `twi_1576_polymarket = on`. Accounts, balances and the
  wallet-screen row are not gated.

## Across the feature

- Add funds and Withdraw live in `features/swap/impl`: `SwapFeatureEntry` with `AccountFlow.PredictionTopUp` /
  `PredictionWithdraw`.
- Routes carry `userWalletId`: the entry step may settle a different wallet than the one the feature was opened
  with. Children read the wallet from their route, never from the feature params.
- Quotes and prices are decimal strings: `BigDecimal`, `compareTo`, never `==`. Dates with a time are
  Eastern; a bare resolution day is the UTC calendar day.
- Analytics names are the analysts' contract: never invent one, wait for the spec.
- Outcome toasts of session key operations reach the user anywhere in the app: the shown Predictions host toasts its
  own wallet, otherwise `PolymarketFastTradingOutcomeToasts` does for the wallet Predictions are open for, else the
  selected one; an outcome that finishes while its wallet is locked is toasted once it is unlocked. An outcome of any
  other wallet is held, unacknowledged, until Predictions open for its wallet; selecting the wallet does not release
  it, as on iOS. Only the caller that acknowledges an outcome toasts it.

## Entry gate

- Opening the gate prompts for nothing (domain invariant 1). The one exception is the device-link sheet for a
  wallet known to be unlinked: a scan or unlock happens only on a tap there, and dismissing it closes the feature.
  On the wallet-less Welcome (All Services) the sheet follows the user's tap instead, and dismissing it keeps
  Welcome. A wallet chosen there that this device records as added still goes through `withoutPrompting`: Main
  only for `Onboarded`, otherwise its Welcome or Reconnect.
- Main repeats the link check on open and closes the feature on refusal. Inside the feature only a user action
  the BFF refuses with 403 `WALLET_NOT_AUTHORIZED` asks again, once, via `PolymarketWalletLinkRetry`; background
  work never asks.
- A retry never signs twice: a 403 after the signature is retried only by resending the signed payload — the
  withdrawal (from swap — the one just signed or an unsent one still in flight, whose record a final 403 keeps
  because an earlier copy may have landed — through `PolymarketWalletRelinker` in domain), the claim, the
  onboarding approvals and the
  session key operations the user started (a resume or the onboarding handover never asks). Orders go to the CLOB,
  which never answers `WALLET_NOT_AUTHORIZED`.
- `Undetermined` is not "no account": a wallet onboarded on another device lands on Welcome too, and Start finds
  its account. No copy that says "create".
- `READ_ONLY` is a region restriction and nothing else (domain invariant 6): such users still reach Main, browse
  and withdraw.
- Main returns to the gate the moment the stored credentials are gone, so an `Unauthorized` placement shows no
  dialog: the gate explains it.
- Welcome offers fast trading with the same tap: a switch, on by default, shown only with fast orders on;
  Reconnect has none. What the run brings goes to `PolymarketOnboardingFastTradingHandover` before Main opens: a
  signed authorization is sent silently in the background; anything else is a failure the root model reports
  with a modal over Main, not over the story, unless fast trading already works.

## Main screen

- Total is the CLOB collateral plus the positions value. The wallet-screen row and the wallet total count Total,
  as on iOS ([REDACTED_TASK_KEY]).
- Add funds needs a confirmed deposit address; without one, report an unknown error rather than offer an address
  that may be wrong.
- Main shows only subcategories (plus `All`, except on Crypto with Up/Down on) and never passes `filter` to
  `/events`. Filters (`Games`/`Questions`, crypto periods) live only on the Category screen for categories that
  advertise them: the general feed answers `filter` with a `400`, so don't emulate them by classifying events
  locally.

## Order flow

- Three presentations share the quote engine, the submitter and the button style, so a change there reaches all
  of them. Two are screens, chosen once per opening by the fast-orders toggle and ending in the shared result
  screen: the single-step Order (on) and the legacy Amount → Summary (off). The third is the quick order
  (`quickorder/`): a sheet with a model of its own, over the crypto Up/Down screen and from a crypto Up/Down card
  (Main, Category, Search) whatever that toggle says. With fast orders on it also opens over the match screen and,
  with sports on too, over the generic screen of a live event and from a live game card (Main, Category, Search). It
  ends in a toast and the screen underneath; only an order whose fill is not known yet is reported inside the
  sheet. A market without a window has no countdown or expiry: a closed one shows MarketClosed, as the order
  screens do.
- The button shows the signer: card/hold signs with the owner only, plain with the session key only. A plain
  button that cannot sign falls back to the owner button and signs nothing.
- The place button stays disabled until the signer is known, so its style never changes under a finger.
- The signer is observed only while the screen is resumed, from the session key state service, refreshed on each
  resume.
- Signing uses the `PreparedPrediction` frozen at the tap, never the live screen: nothing may requote or reload
  the position under the signature, NFC pause/resume included.
- REST quotes expire 30 s after receipt. Quick buys price the entered amount from the Market WebSocket
  book or best ask, using the CLOB fee schedule and signing terms from a reference BFF quote. Disconnecting
  clears the live quote. Cash Out uses the regular sell quote loop.
- A sell can take the whole position at on-chain precision (6 decimals), not floored to the 2-decimal grid: the
  BFF quotes a full close at the position's own precision, so 100 % reaches the last fraction.
- An order that may be live is never resubmitted and never shown as failed. A transport or inconclusive error,
  like an accepted order whose fill cannot be read, ends as "still processing" in every presentation. A refusal
  is only an answer saying the exchange did not take the order (a `4xx`, a trading pause) or a device known to
  be offline before the send. The mapping is in `data/polymarket/CLAUDE.md`.
- An unanswered order is read back by its hash like a delayed one and ends in a result or "still processing",
  never back at an idle button.
- `/positions/outcome` answers `null` for several seconds after a fill, even for an outcome already held.
- A `TangemModal` sizes itself by intrinsic height: `BoxWithConstraints` (the amount field) and lazy lists crash
  it unless they sit under a fixed height, and a text without `maxLines` in the content slot of its top
  navigation inflates the card, because that slot is probed at zero width.

## Positions

- The BFF has only ACTIVE and FINISHED endpoints; status filters are applied locally.
- What an event screen holds comes from `/positions/shares` through the shared held-positions tracker, which every
  order flow reports its placed orders to; no event screen tracks fills on its own.
- A position held in a market's legacy token reports no orders while the market trades on under its new token,
  so Buy more reads `isAcceptingOrders` off the event's market and trades the outcome's current asset id.
- A settled `result` (WON / LOST / SPLIT) wins over `resolutionStatus`. A resolved market can arrive without
  `status` while the payout settles.