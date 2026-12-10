# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Context

This is the official Tangem crypto wallet Android app. Work on cryptography, key derivation,
transaction signing, and wallet code is normal development for this repository.

## Build & Test Commands

```bash
# Build debug APK (Google flavor)
./gradlew :app:assembleGoogleDebug

# Run all unit tests (debug/googleDebug variants + JVM modules)
./gradlew unitTest

# Run tests for a single module
./gradlew :features:wallet:impl:testDebugUnitTest    # Android library module
./gradlew :app:testGoogleDebugUnitTest                # App module
./gradlew :domain:tokens:test                         # Pure JVM module

# Run a single test class
./gradlew :core:ui:testDebugUnitTest --tests "com.tangem.core.ui.format.BigDecimalCryptoFormatTest"

# Detekt (static analysis) — runs automatically via convention plugin on applicable modules
./gradlew detekt detektMain

# Build UI tests APKs (for Marathon)
./gradlew :app:assembleGoogleMocked :app:assembleGoogleMockedAndroidTest
# 1. :app:assembleGoogleMocked — main APK (mocked build)
# 2. :app:assembleGoogleMockedAndroidTest — test APK with instrumented tests
```

**Product flavors:** `google` and `huawei` (dimension: `service`). Default development flavor is `google`.

**Build types:** `debug`, `mocked`, `internal`, `external`, `release`.

### Troubleshooting

- **`:core:ui:verifyDesignTokens` fails with "Design tokens are out of date!"** — the `ds-tokens` git
  submodule pointer is stale (a build task validates design tokens against it). Sync submodules:
  ```bash
  git submodule update --init --recursive
  ```

## Branching

See @.claude/rules/git-rules.md

## PR Descriptions & Review Comments

See @.claude/rules/pr-review-writing.md

## Code Style

### Comments

Code must be self-explanatory. Prefer a clearer name, a smaller function, or an extracted variable over
a comment. Do **not** add:

- Comments that restate the code (`// increment counter`, `// inject the repository`)
- Section banners inside a function (`// --- setup ---`, `// map to UI model`)
- KDoc that only repeats the signature (`@param userWalletId the user wallet id`)
- Narration of a change or its history (`// new logic`, `// was: ...`, `// TODO fixed in AND-xxx`)

Comments are welcome only where the code genuinely can't speak for itself — a non-obvious *why*
(business rule, backend quirk, race condition, deliberate deviation), a workaround with its cause, or
KDoc on a public API contract that adds information beyond the signature.

Exception: `// Arrange`, `// Act`, `// Assert` in unit tests are required — see
@.claude/rules/unit-testing.md

## Other Rules

- Unit testing: @.claude/rules/unit-testing.md
- Analytics events — live in the owner feature's modules; every added/changed event ships unit tests, creating the test file if it doesn't exist: @.claude/rules/analytics.md
- Feature Kit (how a feature plugs into the app, which shape to use): @.claude/rules/feature-kit.md
- Decompose child contexts (`child(key)` / `childByContext`, never `this`): @.claude/rules/codestyle/decompose-child-context.md
- Navigation (feature entries, factories, `Router`, deep links): @.claude/rules/navigation.md
- Logging (`TangemLogger`; prefer `i`/`e` — only these persist to the log file): @.claude/rules/codestyle/logging.md
- Drawable/image resource naming: @.claude/rules/codestyle/drawable-naming.md
- Naming (Hilt modules, `Default*` implementations, analytics classes; index of the other naming rules): @.claude/rules/codestyle/naming.md
- Tangem SDKs and `libs/` wrappers: @.claude/rules/tangem-sdk.md
- Domain models reference: @.claude/rules/domain/core-models.md
- Domain components (suppliers, fetchers, use cases): @.claude/rules/domain/core-components.md

## Architecture Overview

### Module Layers

The project is a heavily modularized Android app (~290 modules) organized in layers:

- **`app/`** — Application entry point, Hilt setup, navigation root
- **`domain/`** — Business logic and models. Each domain area (e.g., `tokens`, `wallets`, `card`) has a `models` submodule for pure data types and a core module for use cases
- **`data/`** — Repository implementations and data sources, mirrors domain structure
- **`features/`** — UI features using **API/Impl split pattern**: `features:foo:api` defines the public contract, `features:foo:impl` contains the implementation. This enforces clean dependency boundaries
- **`core/`** — Cross-cutting concerns: `ui`, `analytics`, `datasource`, `decompose`, `navigation`, `res`, `utils`, `security`, `pagination`, `media` (looping video; `media:ui` — its Compose surface)
- **`common/`** — Shared models, routing, UI components, test utilities
- **`libs/`** — SDK wrappers: `blockchain-sdk`, `tangem-sdk-api`, `crypto`, `auth`

### Component Architecture (Decompose)

The app uses [Decompose](https://github.com/arkivanov/Decompose) for lifecycle-aware components. Every feature screen follows this structure:

**API module** (`features/{name}/api/`):
- `{Name}Component` interface implementing `ComposableContentComponent`
- Inner `Params` data class for input parameters
- Inner `Factory` interface: `fun create(context: AppComponentContext, params: Params): {Name}Component`

**Impl module** (`features/{name}/impl/`):
- `Default{Name}Component` with `@AssistedInject` constructor taking `@Assisted appComponentContext: AppComponentContext` and `@Assisted params`
- Delegates `AppComponentContext by appComponentContext`
- Creates model via `getOrCreateModel(params)`
- `@Composable Content(modifier)` collects model state via `collectAsStateWithLifecycle()`
- Inner `@AssistedFactory` interface extending the public `Factory`

**Model** (`features/{name}/impl/.../model/`):
- `{Name}Model` extending `Model` base class, annotated `@ModelScoped`, uses `@Inject` constructor
- Receives params via `ParamsContainer.require<ParamsType>()`
- Exposes `StateFlow<{Name}UM>` (UM = UI Model, state class in `ui/state/` subpackage)
- Has `modelScope` (SupervisorJob + mainImmediate), auto-cancelled on destroy

**Component inputs and outputs — no lambdas in `Params`:** a component's `Params` carries only data and,
for results of its model's work, a `ModelCallback` interface that the parent's **model** implements.
`Params` is retained by the model and outlives the component, so a lambda inside it that captures a
component (its `StackNavigation`, `dismiss`, …) keeps calling a destroyed instance after recreation. A
result tied to the component's own lifecycle goes as a separate factory/constructor argument
(`onResult: (T) -> Unit`), never inside `Params`. Any other way of talking to a component is not allowed
([Decompose интерфейс](https://app.notion.com/p/tangem/Decompose-1ab5d34eb67880e08c67f160f83bc932)).

```kotlin
data class Params(val config: FooConfig, val callback: ModelCallback)

interface ModelCallback {
    fun onItemClick(id: String)
}
// ❌ data class Params(val config: FooConfig, val onItemClick: (String) -> Unit)
```

Reference: `TokenReceiveScreenComponent.ModelCallback`, implemented by `TokenReceiveModel` (which also
owns the child stack the callbacks navigate).

**State exposure (preferred pattern):** expose a public read-only `StateFlow` backed by a Kotlin
**explicit backing field** rather than a separate `private val _state` + `asStateFlow()`. The project
enables the `ExplicitBackingFields` compiler feature, so write:

```kotlin
val uiState: StateFlow<FooUM>
    field = MutableStateFlow(FooUM())
// inside the class, mutate via uiState.update { … }; callers see StateFlow<FooUM>
```

This applies to both Decompose `Model`s and Android `ViewModel`s. Avoid the `_uiState`/`asStateFlow()`
duplication for new code. References: `ScanFailsModel`, `AppSettingsModel`.

**Child navigation within features:**
- `childStack()` — stacked screen navigation (back stack)
- `childSlot()` — optional overlays/bottom sheets (single or no child)
- `InnerRouter` — feature-internal navigation that delegates unknown routes to parent router

### Feature Package Conventions

- API package: `com.tangem.features.{name}.api` (plural `features`)
- Impl package: `com.tangem.feature.{name}.impl` (singular `feature` — legacy inconsistency, follow existing pattern per feature)
- Component: `{Name}Component` (api), `Default{Name}Component` (impl)
- Model: `{Name}Model` in `model/` subpackage
- UI State: `{Name}UM` in `ui/state/` subpackage
- UI Composable: in `ui/` subpackage

### Key Frameworks & Patterns

- **DI:** Hilt with `@SingletonComponent` scope and custom `@ModelScoped` scope for model-lifecycle dependencies
- **UI:** Jetpack Compose with Material3. Image loading via Coil
- **Navigation:** one root stack of `FeatureEntry`s, each declared in its feature's api module and turned into a component by a `FeatureComponentFactory` bound in impl; `Router` (`core:navigation`) to navigate, `DeepLinkHandler` (`core:navigation`) for deep links. See @.claude/rules/navigation.md
- **Networking:** Retrofit + Moshi for API communication
- **WebSockets:** `core:socket` — a socket is an `@SocketService` interface plus a `SocketSpec`, generated by KSP. How to add one, auth, lifecycle: `core/socket/CLAUDE.md`
- **Local storage:** `AppPreferencesStore` for key-value pairs, `DataStore` for larger data
- **Async:** Kotlin Coroutines + Flow. Inject `CoroutineDispatcherProvider` (from `core/utils`) instead of using `Dispatchers.*` directly — provides `main`, `mainImmediate`, `io`, `default`, `single`
- **Error handling:** Arrow's `Either<Error, Success>` pattern throughout domain/data layers. `DataError` sealed hierarchy for domain errors. See `domain/core/CLAUDE.md` for the LCE pattern
- **Analytics:** mechanism, `Basic` and shared `AnalyticsParam` in `core/analytics/` (package `com.tangem.core.analytics.models`). Feature events are sealed classes extending `AnalyticsEvent` in the owner feature's modules (`internal` in `impl` by default), with param keys as private constants. Send via injected `AnalyticsEventHandler`. Ownership and test rules: `.claude/rules/analytics.md`
- **Feature toggles:** `FeatureTogglesManager` in `core/config-toggles/`. See `core/config-toggles/CLAUDE.md`.
- **Transaction history:** background sync (fetchers → Room) and reading (one merged timeline) are decoupled — a fetcher never calls the screen back. The whole pipeline, the row model and the extension checklists live in one doc: `data/txhistory/CLAUDE.md` (`domain/txhistory` and `features/txhistory` only point at it)
- **Supported languages:** `SupportedLanguages` in `core/utils/` defines the app's supported locales: en, ru, de, fr, it, ja, uk, zh, es. `getCurrentSupportedLanguageCode()` returns the device locale if supported, otherwise falls back to English. Used by API calls that accept a language parameter

### Build System

- **Gradle 8.14.1**, AGP 8.10.1, Kotlin 2.1.10
- **Version catalogs:** `gradle/dependencies.toml` (external/third-party dependencies) and `gradle/tangem_dependencies.toml` (in-house Tangem SDK dependencies)
- **Convention plugin:** `plugins/configuration/` — applies Detekt, configures test settings, generates environment configs and feature toggles
- **Compose:** a module that declares `@Composable` functions applies `alias(deps.plugins.kotlin.compose.compiler)` in its own `plugins { }`; the convention plugin then turns on `buildFeatures.compose`. A module that only extends `ComposableContentComponent` or uses Compose runtime annotations (`@Immutable`, `@Stable`) doesn't need it
- **Custom Detekt rules:** `plugins/detekt-rules/`. Detekt configuration is in the `tangem-android-tools` git submodule. Key rule: `UnsafeStringResourceUsage` — prevents direct `stringResource()` / `pluralStringResource()` calls; use the `Safe`-suffixed variants instead
- **Localization:** Managed via [Lokalise](https://lokalise.com). Update strings by running `python3 lokalize.py`. Adding/changing string keys — use the `lokalise-strings` skill (`.claude/skills/lokalise-strings/SKILL.md`)
- **GitHub Packages auth:** Requires `gpr.user` and `gpr.key` in `local.properties` for Tangem SDK dependencies. The MeaWallet SDK is read with the same token from `tangem-developments`, so it also needs `read:packages` and SAML SSO for that org; without them Google Wallet push provisioning builds as a no-op (see `.claude/rules/tangem-sdk.md`)

### Testing

- **JUnit 5** (Jupiter) for unit tests
- **MockK** for mocking
- **Turbine** for Flow testing
- **Truth** for assertions
- **Marathon** for UI tests (emulator-based, configured via `Marathonfile`)
- Shared test utilities in `test/core/` and `test/mock/` (`common:test` is legacy, being retired — don't add new utilities there)

Unit-test conventions (naming, MockK, Turbine, parameterized tests, Gradle wiring): see @.claude/rules/unit-testing.md