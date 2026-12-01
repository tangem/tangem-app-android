---
description: Polymarket sports — live scores, the sports socket and the match contract
paths:
  - "**/polymarket/**/*Sport*"
  - "**/polymarket/**/*Soccer*"
  - "**/polymarket/**/*Match*"
  - "**/polymarket/**/*Score*"
  - "**/polymarket/**/*soccer*"
---

# Polymarket — sports

What the contracts leave to the client for scores, the sports socket and the match screen. The rest of the wire
contract is in `data/polymarket/CLAUDE.md`; the pages are listed in `data/polymarket/CONTRACTS.md`.

- **State.** REST `dataFetchedAt` competes with WS `last_update` (or receive time). Repeated frames refresh
  liveness, not presentation. Live scores fall back to REST after 60 s of silence; finished scores do not
  expire. Source timestamps accept ISO-8601 and epoch seconds or milliseconds: `last_update` has been absent in
  a live sample.
- **Observer.** `ObservePolymarketSportsStateUseCase` keeps REST team indices with home/away sides; consumers
  must use the same mapping for score and price buttons. Its nonzero `resnapshotRevision` changes after a
  reconnect, and the screen owns the REST fetch that follows. Connection status comes from
  `PolymarketSportsSocket.state()`; observing it alone never opens the socket. Resuming an existing observer
  while connected also requests a snapshot. The state flow may conflate a fast reconnect: keep REST polling as
  the fallback.
- **Metadata** is optional and nullable; `live` is required. Keep scores and periods as raw provider strings and
  teams in provider order. `dataFetchedAt` dates the backend's snapshot, not the game's end.
- **Match detail** (`/sports/{sport}/events/{id}`, one shape for soccer and american football) always
  returns the main match, also for a child id. `NOT_A_MATCH` is a `404`, not a generic-event fallback. Tabs,
  cards and positions keep BFF order; unknown keys or templates and invalid card references are skipped.
  `startTime` is kickoff, `startDate` is event creation. Picker labels can repeat: identify positions by market
  id, keep the signed position line apart from the raw market line, and use each referenced market's trading
  metadata and outcome asset id.