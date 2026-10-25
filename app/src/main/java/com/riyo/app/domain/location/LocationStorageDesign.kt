package com.riyo.app.domain.location

/*
 * A23 STORAGE DESIGN NOTES (design only; this slice has no Room, no schema change, no DataStore, no worker).
 * Storage waits for the Mio round B v30 merge-order decision (ledger / MERGE_ORDER_RECOMMENDATION_2026-10-24.md).
 *
 * INTENDED TABLES (one SQLCipher database, V4 Decision 7; no plaintext fallback; explicit storage-error state; never delete on
 * Riyo's own diagnosis). Shapes are in the KDoc of [PlaceEpisode] (`place_episodes`), [PlaceLabel] (`place_labels`,
 * `place_exclusions`, `place_hidden`, `location_coverage_days`).
 *   - No latitude or longitude column anywhere, no timestamp finer than a 15-minute bucket, no accuracy in metres,
 *     no speed/heading/altitude, no Wi-Fi/cell/Bluetooth identifier, no device identifier, no link to a notification,
 *     contact or app (A23-8, A23-13).
 *   - DataInventory rows (A23-16): owner LIO, sensitivity PERSONAL_DERIVED (tier T4), sync DEVICE_ONLY, retention FIXED_DAYS 30
 *     for episodes, UNTIL_USER_DELETES for labels/exclusions/hidden, 90 days for coverage days. Class P: never uploaded, not
 *     even in an encrypted backup, never an analytics event (data-flow draft DF-09, A24 draft).
 *   - Deletion: [LocationActions] and [LocationRetention] are the exact rules the repository must implement physically;
 *     Erase Everything and Delete-all-location must be verified with `tablesWithRows`.
 *   - "Don't record here" (owner Q6): the exclusion is STORED as the centre cell only (`place_exclusions`); the one-cell ring
 *     (8 neighbours incl. diagonals) is DERIVED by [ExclusionRing] / [PlaceCell.ring] and never stored, so removing the row
 *     lifts the whole area. Exclusions survive restarts and Delete history; only Delete-all-location and Erase Everything
 *     remove them (see [LocationActions]).
 *   - Creating or expanding an exclusion DELETES, in the same transaction, every persisted visit in the centre cell and the 8
 *     ring cells ([LocationActions.excludePlace]), including any persisted OPEN row there. The storage slice must also
 *     close or delete any persisted OPEN row at the moment of exclusion (carry-over 2 from Phase 2): a row left OPEN in the
 *     area would be rebuilt by [ReducerState.restore]. Labels, hidden flags, the exclusion rows and coverage days are not
 *     touched; lifting an exclusion never brings visits back.
 *   - Open-episode persistence: only the [PlaceEpisode] record (state OPEN) at bucket resolution; [ReducerState.restore]
 *     rebuilds from it. Episodes below the minimum dwell are never written.
 *
 * COPY THAT MUST CHANGE BEFORE ANY BUILD THAT READS LOCATION (A23-25; wording is the owner's to approve, none is approved):
 *   1. ui/screens/PrivacyCenterScreen.kt:93 "Nothing else: no location, no identifiers" (becomes false).
 *   2. ui/lio/LioScreen.kt:390 "Location isn't used. Telling one cafe from the next needs precise location all the time ..."
 *   3. AndroidManifest.xml:31-33 comment on ACCESS_COARSE_LOCATION ("one rounded position ... never a trail").
 *   4. data/local/DataInventory.kt (new rows; keep ":9 allowed to leave the device? Today: none" and ":317 not raw location" true).
 *   5. The plain explanation screen before the OS prompt (A23-3) and the second screen before any background request (A23-5c).
 *   6. In-app privacy text listing what A23-8/9/13 store; Play Data Safety text (location collected, stays on the device).
 *   7. Onboarding / Lio places view wording for Show places, Don't record here, Hide, Pause, Delete all location data.
 *   8. "Don't record here" covers the area around the place (about 3 km square, never described as a fixed distance) and
 *      also removes EARLIER visits around the place, not only future ones: wording needs owner approval; none is written. No cell identifier or coordinate may appear in any user-facing text.
 *   9. The pins that must be changed deliberately to an exact allow-list in the same reviewed commit: EvidenceMigrationTest
 *      phase2Sources_referenceNoLocationApi, A20SourceScanTest:156, ContactsOnlySourceScanTest:39, NotificationLifecycleTest:361.
 */
