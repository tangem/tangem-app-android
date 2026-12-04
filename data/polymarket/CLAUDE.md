# Polymarket — data

What the code does not tell you about the BFF / CLOB / bridge / relayer contracts. Identities and
invariants: `domain/polymarket/CLAUDE.md`.

## The contract is a hypothesis

Documented status codes and field shapes on this epic have been wrong again and again. Read the contract from
Notion, never from memory: pages change without notice. `CONTRACTS.md` beside this file lists the pages with
the date the code last matched each one; move that date in the same PR as the code.

## What the contracts leave to the client

- **Live quotes.** Feed subscriptions overlay prices only; callers keep BFF polling for metadata and for quotes
  whose status is not LIVE. After 60 s without a book update it asks for a fresh subscription snapshot and waits
  5 s before marking the quote STALE. The 5 s are a client policy; the spec fixes only the 60 s.
  The quick-buy subscription also tracks depth from snapshots and size changes for its one asset.
- **Categories** (v1, checked on `api.tangem.org`) come with nested `subcategories` and `filters`, as iOS #7571
  reads them; the older MB-691 description of a flat v2 list does not match. A subcategory is requested through
  the same `category` parameter; All uses the parent id. `filter=games|props` is optional and must survive
  pagination. Missing or null lists stay compatible with old responses. Category labels may be Lokalise keys:
  preserve them as supplied.
- **Sports** (state, the observer, metadata, the match detail) are a rule of their own,
  `.claude/rules/polymarket/sports.md`. It loads by itself with any Polymarket file named `*Sport*`, `*Soccer*`,
  `*Match*` or `*Score*`; read it before other work on scores.

## Wire-format traps (each one cost a device session)

- **`resolutionSource` is an optional nullable string, separate from `polymarketRulesUrl`.** Dev responses
  carry URLs or `null` on events (feed, search, details, series); the Notion contracts do not document it.
  Closed positions omit it even when the event has a source; open positions are unverified. Preserve the value
  and accept a missing field.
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
  On the withdrawal endpoints any other `403` problem detail (`status` equal to the code, a `code` or a `reason`) is
  `ForeignDepositWallet`; a bare `403` stays `Unexpected` (iOS rule).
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
- **`/positions/shares` refuses the whole batch for one malformed `conditionId`** (`400`), so ids are filtered
  before sending; it answers ids in lowercase, matched back to the requested ones.
- **`CONDITIONAL-V2` is not in Polymarket's OpenAPI** (only `COLLATERAL` / `CONDITIONAL` are) — the V2 shares
  asset type comes from the migration guide and has not been seen live. The sync before a SELL is best-effort
  for exactly that reason.

## Error-mapping decisions

Every `Either`-returning call is total (`.claude/rules/codestyle/either-error-handling.md`), with two
deliberate exceptions:

- The pagination fetchers (events, positions, activity) throw into the pagination layer — that layer's
  contract.
- CLOB `POST order` never calls an order that may be live a failure. `Ambiguous`, not `Network`, is a network
  error or timeout (the order may have been placed); a `400 … Duplicated.` (OkHttp replays a request whose
  connection failed, and the exchange refuses the copy because it holds the first); and `order match delayed
  due to market conditions`, an order still waiting for its match, as a `400` or inside a `2xx`. A `5xx` is
  `Rejected` only for a `503` trading pause (cancel-only, post-only, disabled) or a `500` `order timed out`;
  those texts come from the [CLOB error reference](https://docs.polymarket.com/resources/error-codes)
  (25.11.2026), not from live answers.
  A request that failed to reach the server while online is not told apart from a drop after sending (core
  gives no cause), so it is looked up as unanswered too; iOS reports it as not sent.

BFF `/wallet*` `409` means approvals were sent before the deploy finished. `/withdraw*` and
`/positions/redeem/call` `409` are told apart by the ProblemDetail `detail` prefix: "A different withdrawal with
nonce" is `NonceTaken`, "Nothing to redeem" is `NothingToRedeem`; any other `409` there is a refusal.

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
  it never derives. Without stored addresses it reads `GET /wallet` by the `wallet-id` header alone — that
  serves a wallet onboarded on another device but yields no balance (no credentials here).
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