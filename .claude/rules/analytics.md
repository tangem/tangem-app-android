# Analytics events

## Ownership

An event belongs to the feature its category belongs to, not to the code that sends it. It lives in
the owner's modules, as a sealed class extending `AnalyticsEvent`:

- by default in the owner's `impl`, `internal`;
- in the owner's `api` when the owner's other modules send it too (`FeedSectionAnalyticsEvent`);
- in the owner's `domain` / `data` / `libs` module when that layer sends it (`StakingAnalyticsEvent`).

`core:analytics` keeps only the mechanism (`AnalyticsEvent`, markers, `AnalyticsEventHandler`),
`Basic` and `AnalyticsParam` members that `Basic`, interceptors or A/B tests read. Don't add feature
events or feature-only params there.

When another module needs to send the owner's event, in this order:

1. The owner's component sends it; the consumer embeds that component through the owner's `api`.
2. The lower layer reports the fact up through a callback (`UnlockWalletErrorHandler`), and the owner
   sends the event.
3. Rarely, an `External<Category>AnalyticsEvents` factory in the owner's `api`
   (`ExternalOnboardingAnalyticsEvents`). Consumer tests use `stubAnalyticsEventsFactory()` from
   `:test:core`.

Params:

- A key is a `private const val` at the bottom of the event file. Reuse an `AnalyticsParam` key only
  when `Basic`, an interceptor or an A/B test reads the same key (`SOURCE`, `BLOCKCHAIN`,
  `TOKEN_PARAM`, …); otherwise declare your own, even if `AnalyticsParam` has one with that name.
- A value type with one owner is nested in that owner's event class; a `Boolean` param is a
  `Boolean` mapped in the event, not a two-value enum.

## Tests are strict

Analytics is business data. A broken event, a renamed param or a send that stopped firing shows no
crash and no UI change, so QA rarely sees it. It turns up weeks later as a hole in a dashboard. Unit
tests are the only thing that catches it, so this rule is **strict**.

### The rule

Every PR that **adds or changes** an analytics event ships unit tests for it in the same PR:

- a new `AnalyticsEvent` subclass
- a new, removed or renamed param, or a change to a param's value mapping
- a renamed `category` / `event`
- a new place that sends an event, or a change to the condition that decides whether it fires

**No existing test file is no excuse.** If the events class (`FooAnalyticsEvent`, `FooEvents`, …)
has no `FooAnalyticsEventTest` yet, create it. You don't have to backfill the events that were there
before. Cover what you add or touch, and the file is there for whoever comes next.

A PR that adds or changes an event without tests is incomplete, and reviewers block it.

### What to test

#### 1. The event contract: id and params

Build the event and check it against the analytics spec:

- `event.id` (`"[Category] Event"`) and the **whole** `event.params` map in one `isEqualTo(mapOf(…))`.
  A whole-map assertion catches an extra or missing param, which a field-by-field check misses.
- Expected values are **string literals copied from the spec** (`"Display Id"`, `"Yes"`), not the
  production constants. If the test reads the same constant as the code, a renamed key still passes.
- Conditional params need a case with the param present **and** a case with it absent.
- Value mappings (enum → string, `Boolean` → `"Yes"`/`"No"`, error → code) are a parameterized test
  over every input, using `@ProvideTestModels` or `@EnumSource`.

References: `PromoBannerAnalyticsEventTest`, `JointAccountAnalyticsEventTest`,
`FeedSectionAnalyticsEventTest`.

#### 2. The send: when it fires

Whatever decides to send the event (a `*AnalyticsSender`, a model, a subscriber) gets a test that
mocks `AnalyticsEventHandler` and verifies the exact event:

```kotlin
verify(exactly = 1) { analyticsEventHandler.send(expectedEvent) }
```

`AnalyticsEvent.equals` compares the class, category, event and params, so `send(expectedEvent)`
checks the payload as well as the call. Where a condition says the event must **not** fire (a
deduplicated "shown" event, an error type that isn't reported), test that too with
`verify(exactly = 0) { analyticsEventHandler.send(any()) }`, or match on the event type.

References: `AddressBookAnalyticsSenderTest`, `WalletWarningsAnalyticsSenderTest`,
`SwapModelSlippageAnalyticsTest`.

### Placement

The test goes in the module that declares the event, with a mirrored package under `src/test/kotlin/`
(for example `features/joint-account/api/src/test/...` for events declared in `api`). Name it after the
events class: `FooAnalyticsEventTest`, `FooAnalyticsSenderTest`. Everything else (JUnit 5, GWT
names, AAA comments, MockK, Truth) follows @.claude/rules/unit-testing.md.