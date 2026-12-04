# Polymarket — contract pages

The contracts live in Notion, `Tangem Wallet / Features / Polymarket Integration`. The date after each page is
when the code last matched it: compare it with the page's last edit and move it in the same PR as the code.

- [BFF onboarding](https://app.notion.com/p/39e5d34eb6788042b112e10747b02827) — `/wallet*`, approvals, `walletId` · 10.09.2026
- [BFF discovery](https://app.notion.com/p/3965d34eb6788015af10eed189d2f6e8) — `/categories`, `/events`, `/search` · 30.10.2026 (page updated 16.10.2026; categories and `filter` checked live on PROD)
- [Soccer match](https://app.notion.com/p/4095d34eb6788145b4a0dc1efdfb561a) — `/sports/soccer/events/{id}` · 11.11.2026 (page revised 05.11.2026; dev responses checked)
- American football match (MB-799) — `/sports/american_football/events/{id}`, a delta to the soccer contract (`two_way` template, six tabs) · 20.11.2026 (NFL and NCAAF dev responses checked)
- [Order flow](https://app.notion.com/p/3ab5d34eb678803e8462c1b95681bdb6) — `/orders/quote`, CLOB order, positions · 26.08.2026
- [Mobile order placement](https://app.notion.com/p/3c35d34eb6788044b0eed0781c44ef18) — order screen rules · 01.09.2026
- [Deposit & withdraw guide](https://app.notion.com/p/3cd5d34eb6788087b7f2c748c6b24a46) — bridge, `/withdraw`, minimums · 17.09.2026
- [Deposit use cases](https://app.notion.com/p/3d55d34eb6788088b536d7d22b5143cc) — add-funds cases · 08.09.2026
- [Tradezone balance](https://app.notion.com/p/3dc5d34eb6788099b050dd757a787996) — polling, `/value`, PnL · 21.09.2026 (PnL not implemented)
- [Polymarket V2 client migration](https://app.notion.com/p/8805d34eb67882d98db581e4245436a6) — Data API `/v2/value` (v1 is off from 24.10.2026), cursor-paged `/positions` and `/positions/closed` · 13.10.2026
- [Positions & rewards](https://app.notion.com/p/3c15d34eb67880859ea2f883ac086d02) — positions, claim · 22.10.2026 (page updated 16.09.2026)
- [Close position](https://app.notion.com/p/3dd5d34eb6788087a944c0d8a60af953) — sell rules · 17.09.2026 (cases 5/7/8 not implemented)
- [Session keys](https://app.notion.com/p/3ea5d34eb67880bcbbf9c4fc82ae4260) — `/wallet/session-keys*`, `sessionKeys`, `reason`, CLOB `session-signers` · 21.10.2026 (checked against the service OpenAPI of the same day)
- [Live data on Predictions feed](https://app.notion.com/p/3fb5d34eb67881a9b682d77162585dfd) — live quotes, sports state · 19.10.2026 (page edited 16.10.2026)
- [Crypto Up/Down (MB-847 / MB-987)](https://app.notion.com/p/4145d34eb67881c38219cea86d531316) — `cryptoUpDown`, required `priceFeed.filter.provider`, `GET /v1/configuration` `chainlinkApiKey`, PolyBolt `auth.chainlink_api_key` · 01.12.2026

No page:

- Activity (`/activity`, `/activity/deposits/reconcile`) — an OpenAPI export · 28.09.2026
- Sports metadata in discovery and open positions — `tangem-09.10.2026-api-docs.json` · 09.10.2026