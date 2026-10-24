package com.riyo.app.domain.zone

import java.time.Duration

/**
 * Stage Z0 (OWNER-ZONE-STAGE1-GO-1024). Pure Kotlin, no Android, no network, nothing stored, nothing reachable from the app.
 * Zone contract R3 is signed (docs/master/ZONE_CONTRACT_DRAFT_R1_2026-10-24.md, ZR-1..ZR-11) but fixes only the small-count K; every figure
 * below is a PROPOSED starting value from the draft, injectable and replaceable.
 *
 * Z11 signed as recommended (R3) as STARTING figures (feed 12, 1 Moment and 5 Echoes a day, 30 days), adjustable after the closed test.
 * OPEN: Z-text-length (draft 6.2/8.4 give 280 for an Echo; a Moment text cap is not in the draft - 1000 here is Z0's own placeholder).
 * OPEN: Z-new-identity (draft 5.5: tighter limits and a hold queue for new identities; the period and the figures are placeholders).
 * OPEN: Z-go-live-delay (draft 6.3: placeholder 6 hours before a post can appear).
 */
data class ZoneLimits(
    val feedPerDay: Int = 12,
    val momentsPerDay: Int = 1,
    val echoesPerDay: Int = 5,
    val reactionsPerDay: Int = 60,
    val reportsPerDay: Int = 10,
    val newIdentityMomentsPerDay: Int = 1,
    val newIdentityEchoesPerDay: Int = 2,
    val newIdentityReactionsPerDay: Int = 20,
    val newIdentityReportsPerDay: Int = 5,
    val newIdentityPeriod: Duration = Duration.ofDays(3),
    val goLiveDelay: Duration = Duration.ofHours(6),
    val expiry: Duration = Duration.ofDays(30),
    val postMaxChars: Int = 1000,
    val echoMaxChars: Int = 280,
    val noteMaxChars: Int = 280,
) {
    init {
        require(feedPerDay > 0 && momentsPerDay > 0 && echoesPerDay > 0 && postMaxChars > 0 && echoMaxChars > 0)
    }
}
