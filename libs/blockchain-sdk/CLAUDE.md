# libs/blockchain-sdk

App-side wrapper of the Blockchain SDK (`com.tangem:blockchain`). Its core is `BlockchainSDKFactory`, the single
source of the SDK factories, built from `BlockchainSdkConfig` and the current list of blockchain providers.

## Getting an SDK factory

Inject `BlockchainSDKFactory` and ask for a factory every time you need one:

| Method | Factory |
|---|---|
| `getWalletManagerFactorySync()` | `WalletManagerFactory` — wallet managers |
| `getMemoValidatorFactorySync()` | `MemoValidatorFactory` — memo / destination tag checks |
| `getAssetsDiscoveryServiceFactorySync()` | `AssetsDiscoveryServiceFactory` |

- `Sync` means the call never waits: it returns the factory built for the current provider list. It is `null` only
  in the first moments after the singleton is created. Treat `null` as "unavailable" and fall back, as
  `data:wallet-manager`'s `WalletManagerFactory`, `DefaultMemoValidatorFacade` and `DefaultAssetsDiscoveryFacade` do.
- Don't keep a factory in a field. A new one is built whenever the provider list changes, and a stored instance
  keeps the old list.

## Startup

`MainViewModel.loadApplicationResources()` calls `init()` once per launch. It loads the provider list (see below)
and stores it, and every factory is rebuilt from the new list.

- The factories are `StateFlow`s started eagerly on the main dispatcher, not on first use, because some features
  (WalletConnect) need a factory as soon as the app starts.
- In release and external builds the list starts empty: until `init()` stores the loaded list, the factories are
  built from an empty provider map, and anything created from them sees no providers.
- On creation the factory also registers `BlockchainExceptionHandler` in the SDK's global `ExceptionHandler`, before
  any SDK network component exists. It reports every switch to the next node host to analytics
  (`BlockchainApiExceptionEvent`).

## Where the provider list comes from

`BlockchainProvidersResponseLoader.load()`:

1. Reads the local config `tangem-app-config/providers_order` from the app assets (the `tangem-app-config`
   submodule) and caches it in memory.
2. Requests the list from the Tangem backend (`BlockchainProvidersApi`).
3. Merges both in `BlockchainProvidersResponseMerger`:
   - a blockchain from the backend replaces the local entry if at least one of its providers is valid; blockchains
     the backend doesn't send keep the local list;
   - dropped from the backend list: unsupported types, private providers whose name is not in
     `ProviderTypeIdMapping`, public URLs that fail URL validation (`wss://` is accepted);
   - every public URL gets a trailing `/`;
   - when the backend lacks blockchains or providers that the result has, the merger reports them to analytics as
     an exception.
4. If the request fails, the local config is used as is.

If the local config is empty or can't be parsed, `load()` returns `null` on Android 16 and lower (the stored list
stays unchanged), while on Android 16 preview and 17+ it still requests the backend and uses its answer.

`BlockchainProviderTypesConverter` then turns the network-id map into `Map<Blockchain, List<ProviderType>>`,
skipping network ids that match no `Blockchain` and logging and skipping provider types it can't map.

## Prod and Dev managers

`BlockchainProvidersTypesManager` holds the list. DI picks the implementation by `BuildConfig.TESTER_MENU_ENABLED`:

| Builds | Manager | Factories are built from |
|---|---|---|
| release, external | `ProdBlockchainProvidersTypesManager` | the list loaded at this launch, kept in memory (`BlockchainProviderTypesStore`) |
| debug, mocked, internal | `DevBlockchainProvidersTypesManager` | an editable copy persisted in DataStore (`changed_providers`) |

The Dev manager still loads the list on every launch, but uses it only to fill the copy on the first launch. After
that the copy wins: **in a tester build, a provider change on the backend has no effect until the copy is reset.**

Tester menu → Blockchain providers (`features:tester`, through `MutableBlockchainProvidersTypesManager`) edits the
copy: reorder, add a public URL, remove a provider. It warns when the copy differs from the loaded list and resets
the copy to that list. The factories pick an edit up at once, but wallet managers created earlier keep their
providers, so restart the app (the screen has a button) to apply it everywhere.

## Adding a private provider

A private provider comes as a name (`"type": "private"`, `"name": "nownodes"`) and maps to an SDK `ProviderType`
through `ProviderTypeIdMapping`. When the SDK gets a new `ProviderType` and the config starts sending its name, add
an entry to `ProviderTypeIdMapping`. Without it the merger drops the provider from the backend list and the
converter drops it from the local one.

## Blockchain SDK feature toggles

`WalletManagerFactoryCreator` passes `BlockchainFeatureToggles` to every `WalletManagerFactory`. Most flags are
hardcoded there; the ones the app decides on go through `WalletManagerFactoryCreator.FeatureToggleValues`, which
`BlockchainSDKFactoryModule.provideWalletManagerFactoryCreator` fills (from `FeatureTogglesManager` while an app
toggle exists, with `true` once it is released).

To put an SDK flag behind an app toggle, add a field to `FeatureToggleValues`, fill it from `FeatureTogglesManager` in
the module and pass it to `BlockchainFeatureToggles`. The values are read once, when the singleton is created, and
the factory is not rebuilt when a toggle changes: a toggle switched in the Tester menu applies after an app restart.