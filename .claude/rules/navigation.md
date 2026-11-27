# Navigation

## Model

- **One root stack** of `FeatureEntry` (`core:navigation`), hosted by `DefaultRoutingComponent` in `:app`. A screen
  another feature can open is a `FeatureEntry` declared in the owner's **api** module.
- **`Router`** (`core:decompose`) is the only way to navigate: `push`, `replaceCurrent`, `replaceAll`, `pop`, `popTo`.
  Components and models use the `Router` of their context. Deep link handlers and app-level singletons get the root
  `Router` from the root component.
- **The root does not know features.** `ChildFactory` passes every entry except the splash (`AppRoute.Initial`) to
  `FeatureComponentFactoryRegistry`, which picks the factory bound to the entry class or its supertype.
- **Inside a feature** screens live in the feature's own `childStack` / `childSlot`. `InnerRouter` handles the
  feature's routes and forwards everything else, including other features' entries, to the parent `Router`.

## Naming

| Type | Module | Visibility | Meaning |
|---|---|---|---|
| `{Feature}FeatureEntry` | api | public | Entry point of a feature, opened from outside. Sealed when the feature has several entries |
| `{Feature}Route` | impl | internal | Screen of the feature's own `childStack` |
| `{Feature}InnerRoute` | impl | internal | Temporary: a feature screen still pushed to the root stack. Carries a TODO to move it into the feature's `childStack` |

Do not add new `*InnerRoute` types: give the feature a `childStack` instead.

## Making a screen openable from another feature

1. **Entry** in the api module, next to the component interface:

   ```kotlin
   sealed interface OnrampFeatureEntry : FeatureEntry {
       data class Buy(val userWalletId: UserWalletId) : OnrampFeatureEntry
       data class Sell(val userWalletId: UserWalletId) : OnrampFeatureEntry
   }
   ```

2. **Factory** in impl (`entry/Default{Feature}ComponentFactory`) maps the entry to the component's `Params`:

   ```kotlin
   internal class DefaultOnrampComponentFactory @Inject constructor(
       private val buyCryptoComponentFactory: BuyCryptoComponent.Factory,
       private val sellCryptoComponentFactory: SellCryptoComponent.Factory,
   ) : FeatureComponentFactory<OnrampFeatureEntry> {

       override fun create(context: AppComponentContext, entry: OnrampFeatureEntry) = when (entry) {
           is OnrampFeatureEntry.Buy -> buyCryptoComponentFactory.create(context, BuyCryptoComponent.Params(entry.userWalletId))
           is OnrampFeatureEntry.Sell -> sellCryptoComponentFactory.create(context, SellCryptoComponent.Params(entry.userWalletId))
       }
   }
   ```

3. **Binding** in impl (`entry/di/{Feature}EntryModule`, `SingletonComponent`):

   ```kotlin
   @Binds
   @IntoMap
   @ClassKey(OnrampFeatureEntry::class)
   fun bindEntryFactory(factory: DefaultOnrampComponentFactory): FeatureComponentFactory<*>
   ```

4. **Callers** depend on the owner's api module and call `router.push(OnrampFeatureEntry.Buy(userWalletId))`.

Rules the registry relies on:

- The `@ClassKey` is the type in `FeatureComponentFactory<E>`. A sealed entry is bound **once**, by its parent; binding
  a parent and one of its subtypes makes the lookup ambiguous and the screen fails to open.
- Factories are created on first use, so a factory constructor must stay cheap and side-effect free.
- An entry is a plain `data class` / `data object`: the root stack is not saved, so no `@Serializable`.

`FeatureEntryRegistrationTest` (`:app`) scans the classpath and fails when an entry has no factory or more than one,
or when a factory is bound under a key it does not handle. A missing binding is otherwise found only at runtime: the
screen does not open and the error is logged and sent to analytics.

## Root-level checks

A few places in `:app` compare the top entry by type: transition animations (`RoutingTransitionAnimationFactory`),
WalletConnect request gating (`WcRoutingModel`), AppsFlyer and `RootDeepLinkDispatcher` readiness. Check them when
adding or renaming an entry that is shown on app start or needs its own transition.

## Deep links

A feature handles its links with a `DeepLinkHandler` (`core:navigation`) bound `@IntoMap` under
`@DeepLinkKey("<scheme>://<host>[/path]")`. `DeepLinkHandlerRegistry` picks the handler with the most specific
matching key; the handler navigates with the root `Router`. Links are built with `DeepLinkBuilder` (`common:routing`).