# Naming

Names not covered elsewhere. Where a rule already exists, it is linked below, not repeated.

## Hilt modules

A Hilt module in a feature's `impl/di` starts with the feature name:

| Module | Installs into | Example |
|---|---|---|
| `<Feature>FeatureModule` or `<Feature>ComponentModule` | `SingletonComponent` — the feature's bindings: component factories, suppliers, handlers, analytics factories | `WelcomeFeatureModule`, `AddressBookComponentModule` |
| `<Feature>ModelModule` | `ModelComponent` — `@IntoMap @ClassKey` model bindings | `AddressBookModelModule` |

Both names are in use for the same purpose; either is fine.

Bare `FeatureModule` / `ModelModule` / `ComponentModule` compile, because each sits in its own
package, but there are already dozens of them: search, "go to class" and Hilt errors can't tell
them apart. Don't add new bare ones. Rename an old one when you touch its file.

## Implementations

The single production implementation of an interface is `Default<Interface>`
(`DefaultSwapComponent` for `SwapComponent`, `DefaultWalletsRepository`). Don't use an `Impl` suffix.
When there are several implementations, name each after what sets it apart from the others.

## Analytics

| What | Name | Where |
|---|---|---|
| Events of one category | `<Name>AnalyticsEvent`, a sealed class | owner module, see `analytics.md` |
| Factory for another module to build the owner's events | `External<Category>AnalyticsEvents` (interface), `DefaultExternal<Category>AnalyticsEvents` | owner `api` / `impl` |
| Class that decides when to send the events | `<Name>AnalyticsSender`, not `<Name>Analytics` | where it is used |
| Tests | `<Name>AnalyticsEventTest`, `<Name>AnalyticsSenderTest` | next to the tested class |

Ownership and the reuse order: @.claude/rules/analytics.md

## Covered elsewhere

| Topic | Where |
|---|---|
| Feature packages, `{Name}Component` / `Default{Name}Component`, `{Name}Model`, `{Name}UM` | `CLAUDE.md` → Feature Package Conventions |
| `{Feature}FeatureEntry`, `{Feature}Route` | @.claude/rules/navigation.md → Naming |
| Kinds of cross-feature contracts (`XSupplier`, `XHandler`, `XComponent`) | @.claude/rules/feature-kit.md |
| Drawables: `ic_`, `img_`, `ill_` | @.claude/rules/codestyle/drawable-naming.md |
| Tests: `FooTest`, GIVEN / WHEN / THEN | @.claude/rules/unit-testing.md |
| Branches, commits | @.claude/rules/git-rules.md |