# Polymarket — data

What the code does not tell you about the BFF / CLOB / bridge / relayer contracts. Identities and
invariants: `domain/polymarket/CLAUDE.md`.

## The contract is a hypothesis

Every documented status code and field shape on this epic has been wrong at least once (a `404` that was a
`400`, UUPS that was a beacon, a 6-call approvals batch that became 13 and then 17, a `walletId` whose
meaning reversed). Read the contract from Notion (`Tangem Wallet / Features / Polymarket Integration`), never from
memory; pages change without notice. Check a page's last-edited date against the date below and update it
in the same PR as the code.

- [BFF onboarding](https://app.notion.com/p/39e5d34eb6788042b112e10747b02827) — `/wallet*`, approvals, `walletId` · 10.09.2026
- [BFF discovery](https://app.notion.com/p/3965d34eb6788015af10eed189d2f6e8) — `/categories`, `/events`, `/search` · 30.10.2026 (page updated 16.10.2026; categories/filter checked live on PROD)
- [Soccer match](https://app.notion.com/p/4095d34eb6788145b4a0dc1efdfb561a) — `/sports/soccer/events/{id}` · 11.11.2026 (page revised 05.11.2026; dev responses checked)
- [Order flow](https://app.notion.com/p/3ab5d34eb678803e8462c1b95681bdb6) — `/orders/quote`, CLOB order, positions · 26.08.2026
- [Mobile order placement](https://app.notion.com/p/3c35d34eb6788044b0eed0781c44ef18) — order screen rules · 01.09.2026
- [Deposit & withdraw guide](https://app.notion.com/p/3cd5d34eb6788087b7f2c748c6b24a46) — bridge, `/withdraw`, minimums · 17.09.2026
- [Deposit use cases](https://app.notion.com/p/3d55d34eb6788088b536d7d22b5143cc) — add-funds cases · 08.09.2026
- [Tradezone balance](https://app.notion.com/p/3dc5d34eb6788099b050dd757a787996) — polling, `/value`, PnL · 21.09.2026 (PnL not implemented)
- [Polymarket V2 client migration](https://app.notion.com/p/8805d34eb67882d98db581e4245436a6) — Data API `/v2/value` (v1 is off from 24.10.2026), cursor-paged `/positions` and `/positions/closed` · 13.10.2026
- [Positions & rewards](https://app.notion.com/p/3c15d34eb67880859ea2f883ac086d02) — positions, claim · 22.10.2026 (page updated 16.09.2026)
- [Close position](https://app.notion.com/p/3dd5d34eb6788087a944c0d8a60af953) — sell rules · 17.09.2026 (cases 5/7/8 not implemented)
- [Session keys](https://app.notion.com/p/3ea5d34eb67880bcbbf9c4fc82ae4260) — `/wallet/session-keys*`, `sessionKeys`, `reason`, CLOB `session-signers` · 21.10.2026 (checked against the service openapi of the same day)

Activity history (`/activity`, `/activity/deposits/reconcile`) was checked against an OpenAPI export on
28.09.2026.

Live quote rules were checked against [Live data on Predictions feed](https://app.notion.com/p/3fb5d34eb67881a9b682d77162585dfd)
on 19.10.2026 (page edited 16.10.2026). The repository overlays prices only; callers keep BFF polling
for metadata and for quotes whose status is not LIVE. After 60 seconds without a book update it requests
a fresh subscription snapshot, allowing 5 seconds for a response before marking the quote STALE.
The grace period is a client policy; the spec only fixes the 60-second watchdog threshold.

Sports state follows section 2 of the same spec ([REDACTED_TASK_KEY]): REST `dataFetchedAt` competes with WS
`last_update` (or receive time). Repeated frames refresh liveness but not presentation. Live scores
fall back to REST after 60 seconds of silence; finished scores do not expire. Source timestamps accept
ISO-8601 and epoch seconds/milliseconds defensively: `last_update` was absent in the 19.10 live sample.
`ObservePolymarketSportsStateUseCase` retains REST team indices with home/away sides; consumers must use
the same mapping for score and price buttons. Its nonzero `resnapshotRevision` changes after reconnect;
the screen owns the resulting REST fetch. Connection status comes from `PolymarketSportsSocket.state()`;
observing it alone never opens the socket. Resuming an existing observer while connected also requests
a snapshot. A fast reconnect may be conflated by the state flow; keep REST polling as the fallback.

Discovery and open-position sports metadata was checked against `tangem-09.10.2026-api-docs.json` on
09.10.2026. Sports fields are optional and nullable; `live` is required. Keep scores and periods as raw
provider strings and teams in provider order. `dataFetchedAt` dates the backend's snapshot, not game end.

Discovery categories checked on `api.tangem.org` on 30.10.2026 return nested `subcategories` and
`filters` in v1, matching iOS #7571. The older MB-691 description of a flat v2 list does not match
that response. A subcategory is requested through the same `category` parameter; All uses the parent
id. `filter=games|props` is optional and must survive pagination. Missing/null lists remain compatible
with old responses. Category labels may be Lokalise keys; preserve them as supplied.

Soccer detail always returns the main match, including for a child ID. `NOT_A_MATCH` is a 404,
not a generic-event fallback. Tabs/cards/positions retain BFF order; unknown keys/templates and
invalid card references are skipped. `startTime` is kickoff; `startDate` is event creation.
Picker labels can repeat: identify positions by market ID, retain the signed position line separately
from the raw market line, and use each referenced market's trading metadata and outcome asset ID.

## Wire-format traps (each one cost a device session)

- **`resolutionSource` is an optional nullable string, separate from `polymarketRulesUrl`.** Live dev
  responses checked on 22.10.2026 carry URLs or `null` on events (feed, search, details and series).
  The Discovery and Positions Notion contracts do not document it yet. Closed positions currently omit
  it even when the event has a source; open-position coverage is unverified because the test wallet was
  empty. Preserve the value and accept a missing field until the backend rollout is complete.
- **The CLOB answers `400 "Could not derive api key!"`, not `404`, for an address with no key yet.** That
  body, and the `404` the spec documents, are the only answers that send `DeriveApiCredentialsUseCase` to
  `POST auth/api-key`.
- **The deposit wallet is a beacon proxy, not UUPS.** The CREATE2 init code was verified against 60 real
  factory deployments; a wrong one shows up only as `400 "depositWalletAddress does not match the derived
  deposit wallet"` from `/wallet/deploy`.
- **Express answers with lower-cased addresses and matches pairs by string equality.** A checksum-cased
  `COLLATERAL` / USDC address shows "Unsupported swap pair" for a pair Express supports.
- **`chainId` in bridge `/supported-assets` is a string**; `minCheckoutUsd` arrives as either string or number.
- **L2 HMAC** signs `timestamp + method + requestPath [+ body]` with the base64url-decoded secret
  (mirrors `py-clob-client`). `requestPath` is verbatim — leading slash, no query string. The passphrase
  travels in the clear and is not part of the HMAC. `POLY_ADDRESS` is the address the API key belongs to — for
  session credentials the session key's, lower-case as iOS sends it. `GET price` is public: send no auth headers.
- **`ClobAuth` EIP-712 domain has no `verifyingContract`; the `DepositWallet` batch domain does.** The CTF
  and neg-risk exchanges share name and version `"2"` and differ only in `verifyingContract`; ExchangeV3 (V2
  markets) keeps the name with version `"3"`. Its separator is what the contract answers to `domainSeparator()`.
- **ERC-7739 is not in the Blockchain SDK** — it is ported here. The order signature is the inner `R‖S‖V`
  followed by the exchange domain separator, the order struct hash, the type description and its 2-byte
  length. A byte-level mistake surfaces only as a CLOB rejection, so change the builders vector-first: the
  known-answer tests are read off the chain.
- **Errors are RFC-7807 problem details.** The session-key endpoints add a machine-readable `reason`
  (`PolymarketSessionKeyErrorResolver` branches on it; a `401` carries none). Elsewhere the `422` sub-cases
  (relayer rejections) are matched on the `detail` text; unknown text must fall back to `Other`, never fail.
  A `403` with `code: WALLET_NOT_AUTHORIZED` (wallet not registered for the device) is `WalletNotAuthorized`,
  matched before the status.
- **`sessionKeys` in `GET /wallet` is filled only on the lookup by `walletId`.** An element that does not
  decode is dropped, not the wallet status. CLOB `session-signers` sends `valid_until` as a number or a
  string; Moshi's `Long` adapter reads both.
- **Activity amounts and prices are decimal strings**; market / order / redemption metadata may be absent.
  `reconcile` answers `202 {state: SCANNING, retryAfterSeconds}` — it starts or joins a scan, it does not
  report completion. Cursors are opaque: keep them across retries, reset on filter change, reject cycles.
- **Positions pages take a `limit` or a `cursor`, never both** — a cursor with a limit, a sort or an offset is a
  `400`, as is a cursor from another list or wallet. A `400` on a cursor is `StaleCursor`; the session answers it
  with a fresh first page. The order is the BFF's (open: current value descending, closed: latest first) and is
  not negotiable per request.
- **`CONDITIONAL-V2` is not in Polymarket's OpenAPI** (only `COLLATERAL` / `CONDITIONAL` are) — the V2 shares
  asset type comes from the migration guide and has not been seen live. The sync before a SELL is best-effort
  for exactly that reason.

## Error-mapping decisions

Every `Either`-returning call is total (`.claude/rules/codestyle/either-error-handling.md`), with two
deliberate exceptions:

- The pagination fetchers (events, positions, activity) throw into the pagination layer — that layer's
  contract.
- CLOB `POST order` maps network / timeout to `Ambiguous`, not `Network`: the order may have been placed
  despite the failed response. So is a `400 … Duplicated.`: OkHttp replays a request whose connection failed,
  and the copy is refused because the exchange holds the first one; and `order match delayed due to market
  conditions`, an order still waiting for its match, whether it comes as a `400` or inside a `2xx`. A `5xx` is
  `Rejected` only for a `503` trading pause (cancel-only, post-only, disabled) or a `500` `order timed out`;
  those texts come from the [CLOB error reference](https://docs.polymarket.com/resources/error-codes)
  (25.11.2026), not from live answers.

BFF `/wallet*` `409` means approvals were sent before the deploy finished; `/withdraw*` `409` means the same
nonce was already submitted; `/positions/redeem/call` `409` means nothing to redeem (claimed elsewhere, or an
unsupported market version) — none is a generic conflict.

## Stores

- **Everything per wallet is keyed by `UserWalletId` and wiped by `PolymarketUserWalletDataCleaner`.**
  `UserWalletId` is derived from the wallet key, so a deleted-and-re-added wallet reproduces every storage
  key and would otherwise inherit the old CLOB credentials without a card tap. Credentials are keyed by
  `UserWalletId`, not by owner EOA, because deletion removes the wallet before per-wallet cleanup runs and
  the EOA can only be derived *from* the wallet. A new per-wallet store must join the cleaner.
- **`PredictionAccountStatusStore` writes wait for the disk preload** so a deletion during startup is not
  resurrected by the snapshot; reads never wait.
- **The bridge catalogue (`/supported-assets`) lives for the session** and only a successful answer fills it.
  The funding-requisites refresh always re-fetches it, as iOS does, so a retry or pull-to-refresh can heal a bad
  answer; the withdraw flow reads the stored copy.
- **`DefaultPolymarketOnboardedStore` is only an optimisation** over asking the BFF; every read failure
  degrades to "not recorded".

## Account status

- The fetcher runs for every wallet on the wallet screen, including ones that never opened the feature, so
  it never derives. Without stored addresses it reads `GET /wallet?walletId` — that serves a wallet
  onboarded on another device but yields no balance (no credentials here).
- On failure it keeps the cached value and marks it un-refreshed; it never writes "empty" on the strength
  of a failed question. Exception: a balance `KeyNotFound` / `InvalidSignature` commits `Onboarded` — after
  a `401` the credentials are gone, so that is a fact, not a failed read.
- `Active` has two writers — the fetcher owns the balance, `DefaultPredictionDepositAddressWriter` the
  deposit address — so both commit through `PredictionAccountStatusStore.update` with a transform over the
  value current at commit time, never a whole value read earlier. Accepted race: the slower of two
  overlapping refreshes may commit the older balance, or flag a fresh value `ONLY_CACHE`; the next poll
  heals it. Revisit if a user-visible write that does not self-heal lands here (an optimistic debit after
  an order, say).

## Signing

The signer uses only an owner key that is **already derived and stored** (`NotDerived` otherwise). A card
session or hot-wallet unlock is opened for derivation only by `DefaultPolymarketEoaDeriver` and by
`DefaultPolymarketSigningSession` — the onboarding path, which derives, runs its `prepare` (status and nonce
reads, bounded by the caller's timeout) and signs once on one tap. Card and hot signers return raw `r‖s`; `v`
is recovered afterwards.