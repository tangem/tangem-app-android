# Polymarket — domain

Rules of the prediction account the code does not make evident. Read before touching anything that signs,
deploys or moves funds. Wire contract: `data/polymarket/CLAUDE.md`.

## Identities

One Tangem wallet ↔ one Polymarket account; confusing these three is the classic defect.

- **Owner EOA** — `m/44'/60'/999899'/0/0`, signs everything. Hardened, no network: onboarding needs nothing in the
  portfolio. Must match iOS and the SDK byte for byte.
- **Deposit wallet** — CREATE2 proxy on Polygon from the owner EOA. Holds the funds; `maker`/`signer` of orders.
- **`walletId`** = `UserWalletId.stringValue`. BFF correlation key only: the `wallet-id` header on every call, never a
  query or body field, never a derivation input, never sent to the bridge.
- Onboarding falls back to one read by `ownerAddress` only when the `walletId` read is `NOT_CREATED` or fails:
  wallets deployed before the BFF bound them to a wallet id are found only so.

## Invariants — expensive to break

1. **Opening a screen prompts for nothing**, except the device-link sheet at the feature entry and on Main.
   Background reads use `stored` / `withoutPrompting`; their `null` means "not derived here", never "no account".
2. **One tap per onboarding run** (`PolymarketSigningSession`): derivation, reads and every signature share one
   card session / unlock. The derived key is stored at once, so a retry costs one tap too.
3. **Approvals are really checked only on a fresh wallet** — an approved one answers `READY_TO_TRADE` to any batch.
4. **The approvals batch is not pinned by the backend** (6 → 13 → 17 calls without notice); a change breaks the
   app with a BFF `400` until a release ships.
5. **Collateral (pUSD) ≠ top-up token (USDC).** Only `PolymarketDepositAsset.CATALOG` assets the bridge lists with
   the same contract and decimals are offered: a wrong token or chain is lost.
6. **The region is read by the flow that commits**, never passed by the route. Unreadable → existing account
   stays browsable and withdrawable, nothing new commits. `READ_ONLY` means geoblock only.
7. **The prediction account never blocks other accounts**: its supplier is `combine`d on the wallet screen, so it
   emits on subscription even when empty and never shows `Loading` over a stored value.
8. **Ready backend status ≠ able to trade.** Credentials live only on this device → `Reconnect` signs ClobAuth
   only. A CLOB `401` drops the credentials, never `PolymarketOnboardedStore`. Session key credentials are derived
   in memory and never touch the owner's (`PolymarketCredentialsLock` is the owner's only).
9. **A withdrawal is persisted before it is submitted**; cleared only on a terminal receipt, a rejected submit
   (including a final 403 `WALLET_NOT_AUTHORIZED`, via `discardUnsent`), a status read refused for good (the
   tracker stops on it), or once an unsettled batch, acknowledged or not, is 5 min past its deadline (iOS rule).
   Any `409` is a rejected submit: the BFF answers our own batch, resent, with `202`.
   Only `409` "A different withdrawal with nonce" says a withdrawal is still in progress. A resend (the tracker's, or
   the one after an unanswered submit) is refused only by a `409`, which clears the record, or by
   `WALLET_NOT_AUTHORIZED` when none of this resend's own copies went unanswered, which keeps it for `discardUnsent`
   or the grace; anything else keeps the record and is `Unconfirmed`, which the tracker retries. The resend after
   relinking the batch just signed follows a refusal and is judged as a first submit; after relinking an unsent one
   still in flight it stays a resend. An offline submit (`NoConnection`) left nothing: not resent, the record is
   cleared.
10. **The local confirmation is a fallback.** The entry gate re-reads `GET /wallet`; `DEPLOYED` sends the user to
    the approvals step (not a new account), `NOT_CREATED` clears the record.

## Onboarding

- `PolymarketWalletStatus.UNKNOWN` = keep polling. The run has no deadline and resumes from the reported status.
- A status poll that fails on the network or with a `5xx` is skipped; the fourth such failure in a row ends the run.
- Credentials: derive first, create only on "no key yet".
- Approvals are sent under `PolymarketDepositWalletLock` and hold it until any run sees `READY_TO_TRADE` (freed
  before `Ready`), an answered refusal or their deadline; `APPROVALS_FAILED` (BFF timeout or relayer failure, not
  on-chain) keeps it. A new approvals batch takes over the hold up to the later deadline and keeps it if refused;
  anything else that would refuse it fails the run with retryable `WalletBusy`, before the tap when the run may
  relay a batch (not onboarded, or fast trading asked) and again right before signing whenever it will (an
  onboarded wallet's re-approvals included). A hold taken while signing is caught by the approvals submit; the
  fast trading authorization, handed over unsent, by the session key operation that sends it.
- `PolymarketOnboardedStore` follows backend reads: `READY_TO_TRADE` records, `NOT_CREATED` clears, others keep.
- Fast trading asked for with a run is authorized in its one tap: the session key authorization is signed on `n+1`
  behind the approvals (1140 s — the BFF caps a deadline at 20 min by its own clock, the device sets it by its own)
  or on the wallet's nonce when none are owed (600 s), and not at all while approvals are in flight. `Ready` hands
  it over unsent, and only when the wallet nonce read back is the one it was signed for and it is still in time:
  approvals that were never relayed leave `n+1` unusable. Preparing it never fails the run.

## Orders

- Relayer batches expire in 600 s; a follow-up session key batch in 1200 s. Withdrawal `resend` refuses an unsent
  batch past its deadline with `Expired` and keeps it until the 5 min grace ends.
- `signatureType = 3` (deposit wallet) in ERC-7739. Exchange and domain only via `PolymarketExchangeDomain.of`;
  anything else is refused before the card is asked. The signed order is re-validated before it is sent.
- The quote is checked against the request before the card is asked (iOS rule): same side, no more given than
  entered, implied price within the user's slippage plus a tick of the quoted average price.
- SELL: `makerAmount = shares`, `takerAmount = collateral`; BUY the reverse.
- An order sent without a usable answer is looked up by its EIP-712 hash, the CLOB order id, for 30 s like a delayed
  one; "not found" means not visible yet. An outcome still unknown then is "still processing", never a failure.
- Session route: `maker = signer = deposit wallet`, signature in `PolymarketSessionKeyEnvelope`; an envelope on the
  owner route is refused. The route comes from `PolymarketOrderSigningRouter` (a BFF record is required, unlike iOS)
  unless the preference is `OWNER_ONLY`.
- A session key refused by the CLOB (`401`, a signer/authorization `4xx` message, `NotSent`) stays out of trading
  until a new authorization or restart. The order is never re-signed with the owner key behind the user's back: the
  user confirms it again on the owner button. A bare `403` is a geoblock, not a refusal.

## Session key lifecycle

- Every relayer batch takes the next deposit-wallet nonce → claim, withdrawal and lifecycle share
  `PolymarketDepositWalletLock`, each reading its nonce under it. A lifecycle batch holds the wallet from just before
  its send (a revoke-then-authorize pair — renew, resume, revoke-first replace: from signing, revoke `n` and
  authorize `n+1`, through its accepted authorization) until it settles, a refusal proves no copy can execute, or its
  deadline; in memory only — a restart drops it, unlike the withdrawal record. A claim or withdrawal never waits for
  a lifecycle op: it fails at once with `WalletBusy` (iOS parity); the withdrawal tracker retries its resend. A
  recorded withdrawal holds the deposit wallet until its deadline plus the settlement grace, an unreadable one until
  restart: claims get `WalletBusy`, lifecycle operations `OperationInProgress`.
- Renew / replace keep the signed revocation and authorization in `PolymarketPendingAuthorizationStore` (Keystore)
  before the revocation is sent, until the authorization is accepted, refused or past its deadline. Entering
  Predictions resumes it as the operation that signed it (Extend / Activate; retries after 10, 20, 40 s);
  meanwhile claims, withdrawals and new lifecycle operations are refused. The wallet nonce tells what is left:
  `n` → send the revocation, `n+1` → the authorization.
- One lifecycle operation per wallet; the UI starts them only through `PolymarketSessionKeyOperationRunner` (app
  scope — leaving the screen must not drop a pre-signed authorization). `Activate` picks enable / renew / replace.
- `ActivateSigned` sends the authorization an onboarding run signed and signs nothing. What a signing settles just
  before its send is checked again under the lock: past the deadline or off the wallet nonce it is `StaleSignature`,
  for a key the device no longer holds `KeyMissing`, and nothing is sent. Refused, it never resumes a kept renewal
  pair: that pair belongs to the operation that signed it.
- Nothing is signed twice without the user: a refused or expired signature → `StaleSignature`. Only an unanswered or
  `502` send is repeated, or a `WALLET_NOT_AUTHORIZED` one once the user linked the wallet; the link sheet waits
  under the deposit wallet lock, so claims and withdrawals answer `WalletBusy` meanwhile. Exception: the
  authorization after a revocation is resent on `RELAYER_REJECTED` (BFF says `REVOKED` while the revocation is in
  flight; iOS does not resend).
- A key the BFF stops listing while `REVOKING` counts as revoked only once Polymarket no longer lists the signer;
  otherwise the outcome is unsettled and the next refresh shows the truth.
- The outcome stays in the runner until the host acknowledges it; nothing offers Activate while an operation runs.
- A listed signer is ours only with scopes exactly `{CLOB}` and the record's `validUntil` to the second.
  Readiness and reconciliation share it; the own key listed with other terms is foreign, missing and not traded.
- The session key signs an order only when its BFF record is scoped to `CLOB` alone too (iOS #8329).
- No order is signed with the session key while a lifecycle operation on the held key runs, a toggle included, or a
  kept renewal pair may still land: the owner signs (iOS `isIdle`). Revoking or toggling another key does not block
  it (deviation from iOS). Android additions: the kept pair, and an operation that starts while a session order is
  signed stops it before the send.
- Readiness lives in memory only, as on iOS: reconciliation restores it from the signer list (Predictions screens,
  fast trading settings, and an order sheet whose held key is not tradable). An unread signer list drops it: the
  owner signs until a read lists the key again; a failed read is repeated while observed, backing off from 30 s
  to 5 min.
- An `ACTIVE` key Polymarket does not list after 10 reads (~27 s) still finishes the operation successfully, not
  ready: the owner signs until reconciliation marks it ready (iOS rule). Only a key that is not `ACTIVE` fails.

## Held positions

- Held shares live in memory only, one store per wallet for every screen. A placed order shows as confirming until
  the server shows it or its deadline passes; a closing sale hides the position at once.
- A sale whose fill is unknown keeps the position confirming, so it cannot be cashed out again until the server
  answers or the deadline passes.
- Shares are read and confirming positions polled only while a screen observes them. A failed read keeps what is
  shown; without stored addresses nothing is read.

## Claims

- Only BFF-served redeem calls that `PredictionRedeemCallValidator` accepted are signed; a position without a known
  `version` is never claimed.
- A claim holds the deposit wallet from its send until `CONFIRMED`/`FAILED`, an answered refusal
  (`WALLET_NOT_AUTHORIZED` even after an unanswered copy) or its deadline; a repeated claim meanwhile gets `WalletBusy`.
  A resend refused otherwise holds the wallet as `UNCONFIRMED_CLAIM` until the deadline: it and every claim meanwhile
  are `Unconfirmed` without a receipt (iOS #8494). An offline submit is not resent and holds nothing.
- `POST redeem` declares no `409`: one is `Unexpected`, never a refusal or a claimed position.

## Funds

- Requisites are written after the deposit address: requisites available ⇒ the address is confirmed.
- `syncBalanceAllowance` before `getBalanceAllowance` — the CLOB caches the figure; a SELL syncs its shares first
  (best-effort).
- Funding window (5 s polling, up to 90 s) opens only on a send this app made. Only a top-up awaits funds (shows
  "Awaiting funds" and reconciles deposits); an order only speeds up polling.
- Positions value is read beside the collateral and persisted with the status; one failed read never hides the
  other's answer (deviation from iOS). `PredictionTotalBalance.of` is the only place they are added.
- Withdraw: USDC · Polygon only, no minimum; the tracker starts from the withdraw flow only (known gap).

## Account support

`isPredictionAccountSupported` ignores the lock; only `GetPolymarketEligibleWalletsUseCase` (wallet picker) respects
it.