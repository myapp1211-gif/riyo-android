# DIO design freeze — Stream 1: domain model

Branch `dio-freeze-model` from `dio-prototype` @ `a91ca18`. PROTOTYPE; owner review gate before any merge.

## Built

- `domain/engine/dio/world/DioWorldModel.kt`: the shared contract (`DioGrammar`, `DioChangeType`, `DioSituationType`,
  `DioCoverage`, `DioStage`, `DioSituation` (+ `interpretation`), `DioAreaSummary` (`needsMeCount`, `settledRecentCount`,
  `activityLevel`, `lastChanged`; aliases `needsMe`, `settled`, `activity`), `DioChange`, `DioWorld`, `DioObservation`) and
  `DioWorldModel.of(source, now, zone, lastLooked, observation)`; helpers `homeBands`, `homeNeedsYou`,
  `homeNeedsYouByArea`, `leadOf`, `typeOf`, `eventLine`, `strings`.
- `domain/engine/dio/world/DioLastLooked.kt`: lastLooked in memory + DataStore (`DioLastLooked.of(c.settings)`,
  `.value`, `.markLeft(at)`).
- Outside the package (required by the brief, minimal): `data/prefs/SettingsRepository.kt` (+key `dio_last_looked_at`,
  `RiyoSettings.dioLastLookedAt`, `setDioLastLooked`), `data/local/DataInventory.kt` (+key in the operational group).
- Tests: `test/.../domain/dio/world/DioWorldModelTest.kt`.

## How streams 2 and 3 use it

```kotlin
val lastLooked = DioLastLooked.of(c.settings)
combine(dioSourceFlow(c), lastLooked.value, c.visibility.observePeriods(now - 30 * DAY)) { s, ll, periods ->
    DioWorldModel.of(s, s.now, s.zone, ll, DioObservation(visibilityState, periods))
}.flowOn(Dispatchers.Default)
// on leaving the landing: scope.launch { lastLooked.markLeft(System.currentTimeMillis()) }
```

`visibilityState` comes from `rememberDioCoverage` (Compose) or `Visibility.state(...)`; pass `DioObservation.NOT_PROVIDED`
only when it is genuinely unknown (everything is then PARTIAL).

Mapping, supported/unsupported per type, determinism and performance: [`../freeze/MODEL.md`](../freeze/MODEL.md).
Conflicts: [`../conflicts/freeze.md`](../conflicts/freeze.md) (F1-1…F1-15).
