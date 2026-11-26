# Polymarket — feature

Rules of "Predictions" that the code does not make evident. Read the domain invariants
(`domain/polymarket/CLAUDE.md`) before adding a screen that can sign, prompt or move funds.

## Across the feature

- `TWI_1700_POLYMARKET_PHASE_TWO_ENABLED` gates all D2 behavior through
  `PolymarketFeatureToggles.isPolymarketPhaseTwoEnabled`: sports cards and scores, the soccer screen, abbreviated outcome
  labels, live quotes. Gate both UI mapping/navigation
  and data subscriptions; hiding a component alone must not leave its D2 socket or polling active.
  With D2 off, preserve the D1 REST presentation and outcome click targets. Test both flag values at
  each integration boundary. Reusable data/socket implementations can remain flag-independent and cold.
- `TWI_1912_POLYMARKET_EVENT_CHARTS_ENABLED` (`isPolymarketEventChartsEnabled`) alone switches the probability
  chart and its price-history requests on the event and soccer screens, as on iOS: the event screen shows it
  with D2 off too. The soccer screen itself stays under phase two.
- `TWI_1882_POLYMARKET_CRYPTO_UP_DOWN_ENABLED` (`isPolymarketCryptoUpDownEnabled`) alone switches the crypto
  Up/Down event screen with its price stream and quotes: it needs neither phase two nor fast orders, as on
  iOS. Up and Down there open the quick order, a sheet over the screen, whatever the fast-orders toggle says;
  that toggle still decides whether a session key may sign it. An event is Up/Down by its `cryptoWindow`,
  never by `eventType`, which is `crypto` for every crypto event.
- The feed's Predictions block is gated by Amplitude `twi_1576_polymarket = on`. Accounts, balances and the
  wallet-screen row are not gated.
- Add funds and Withdraw are not screens of this module: they are `AppRoute.Swap` with
  `AccountFlow.PredictionTopUp` / `PredictionWithdraw`, implemented in `features/swap/impl`.
- Routes carry `userWalletId` on purpose: the entry step may settle a different wallet than the one the feature
  was opened with. Children read the wallet from their route, never from the feature params.
- Quotes and prices are decimal strings: `BigDecimal`, `compareTo`, never `==`. Market end dates are Eastern time.
- Analytics names are the analysts' contract — never invent one; wait for the spec.

## Entry gate

- Opening the gate prompts for nothing — no NFC, no biometrics (domain invariant 1) — except the device-link sheet
  for a wallet known to be unlinked; a scan or unlock happens only on a tap there, and dismissing it closes the feature.
- Main repeats the link check on open and closes the feature on refusal. Inside the feature only a user action the
  BFF refuses with 403 `WALLET_NOT_AUTHORIZED` asks again, once, via `PolymarketWalletLinkRetry`; background work never asks.
- A retry never signs twice: a 403 after the signature is retried only by resending the signed payload (the
  withdrawal, through `PolymarketWalletRelinker` from swap). Session key operations and onboarding are not retried.
- `Undetermined` is not "no account": a wallet onboarded on another device lands on Welcome too, and Start finds
  its account. Don't add copy that says "create".
- `READ_ONLY` means a region restriction; such users still reach Main, browse and withdraw. Reuse it for another
  cause and the UI lies.
- Main returns to the gate the moment the stored credentials are gone, so an `Unauthorized` placement shows no
  dialog and leaves the gate to explain it.
- Welcome offers fast trading with the same tap: a switch, on by default, shown only with fast orders on; Reconnect
  has none. What the run brings goes to `PolymarketOnboardingFastTradingHandover` before Main opens: a signed
  authorization is sent in the background and silently, anything else is a failure the root model reports with a
  modal once the feature is visible — over Main, not over the story — unless fast trading already works.

## Main screen

- Total adds the positions value to the CLOB collateral. The wallet-screen row and the wallet total count Total,
  as on iOS ([REDACTED_TASK_KEY]).
- Add funds needs a confirmed deposit address; without one, report an unknown error rather than offer an address
  that may be wrong.
- Games/Questions exist only on categories that advertise them: the general feed answers `filter` with 400, so
  don't emulate them by classifying events locally.

## Order flow

- Two flows, chosen once per opening by `isPolymarketFastOrdersEnabled` (`TWI_1881_POLYMARKET_FAST_ORDERS_ENABLED`, also gates session keys): single-step Order, or legacy
  Amount → Summary. The quote engine, the submitter and the result screen are shared, so a change there reaches
  both flows.
- The button shows the signer: the card/hold button signs with the owner only, the plain one with the session key
  only. A plain button that cannot sign falls back to the owner button and signs nothing.
- The place button stays disabled until the signer is known, so its style never changes under a finger.
- Signing uses the `PreparedPrediction` frozen at the tap, never the live screen: nothing may requote or reload
  the position under the signature, NFC pause/resume included.
- A quote older than 30 s at the tap is refused, as on iOS.
- The most a sell can take is the whole position at on-chain precision (6 decimals), not floored to the 2-decimal
  grid: the BFF quotes a full close at the position's own precision, so 100 % reaches the last fraction.
- A transport or inconclusive error does not prove rejection: never resubmit automatically, the order may already
  be live. Such an order, like one accepted whose fill cannot be read, ends as "still processing" in every
  presentation, never as a failure; a refusal is only an answer saying the exchange did not take the order (a
  `4xx`, a trading pause) or a device known to be offline before the send.
- `/positions/outcome` answers `null` for several seconds after a fill, even for an outcome already held.
- The quick order (`quickorder/`) is a third presentation of the order: a sheet with a model of its own over the
  same quote engine, submitter and button style. It ends in a toast and the screen underneath, never in the
  result screen; only an order whose fill is not known yet is reported inside the sheet.
- A `TangemModal` sizes itself by intrinsic height, so `BoxWithConstraints` (the amount field) and lazy lists
  crash it unless they sit under a fixed height, and a text without `maxLines` in the content slot of its top
  navigation inflates the card: that slot is probed at zero width.

## Positions

- The BFF has only ACTIVE and FINISHED endpoints; status filters are applied locally.
- A position held in a market's legacy token reports no orders while the market trades on under its new token, so
  Buy more reads `isAcceptingOrders` off the event's market and trades the outcome's current asset id.
- A settled `result` (WON / LOST / SPLIT) wins over `resolutionStatus`. A resolved market can arrive without
  `status` while the payout settles.