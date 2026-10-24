package com.riyo.app.domain.zone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** ZT1, ZT2 (type level), ZT3, ZT11, ZT24: the publish validator. It outputs a value; nothing here sends anything. */
class ZonePublishValidatorTest {
    private val v = ZonePublishValidator(ZoneId.of("Asia/Kolkata"))

    private fun ready(memory: ZoneMemoryInput = Samples.memory(), choices: ShareChoices = Samples.choices(), shared: Set<MemoryRef> = emptySet()) =
        v.prepare(memory, choices, shared) as PrepareResult.Ready

    private fun refusals(r: PrepareResult) = (r as PrepareResult.Refused).reasons

    @Test fun zt1_onlyAConfirmedMemoryPasses() {
        assertTrue(v.prepare(Samples.memory(), Samples.choices()) is PrepareResult.Ready)
        assertEquals(listOf(PublishRefusal.NOT_CONFIRMED), refusals(v.prepare(Samples.memory(status = MemoryStatus.CANDIDATE), Samples.choices())))
        assertEquals(listOf(PublishRefusal.NOT_CONFIRMED), refusals(v.prepare(Samples.memory(status = MemoryStatus.UNCONFIRMED), Samples.choices())))
        assertEquals(listOf(PublishRefusal.MEMORY_DELETED), refusals(v.prepare(Samples.memory(status = MemoryStatus.DELETED), Samples.choices())))
        assertEquals(listOf(PublishRefusal.TEXT_EMPTY), refusals(v.prepare(Samples.memory(), Samples.choices("   "))))
    }

    @Test fun textLengthIsCappedByTheProposedLimit() {
        val limit = ZoneLimits().postMaxChars
        assertTrue(v.prepare(Samples.memory(), Samples.choices("a".repeat(limit))) is PrepareResult.Ready)
        assertEquals(listOf(PublishRefusal.TEXT_TOO_LONG), refusals(v.prepare(Samples.memory(), Samples.choices("a".repeat(limit + 1)))))
    }

    @Test fun zt24_oneMemoryCannotBeSharedTwiceAtOnce() {
        val m = Samples.memory(ref = "m7")
        assertEquals(listOf(PublishRefusal.ALREADY_SHARED), refusals(v.prepare(m, Samples.choices(), setOf(MemoryRef("m7")))))
        assertTrue("another memory is unaffected", v.prepare(m, Samples.choices(), setOf(MemoryRef("other"))) is PrepareResult.Ready)
    }

    @Test fun zt24_noPayloadWithoutAnExplicitUserAct_andTheActIsBoundToThePreview() {
        val r1 = ready()
        // approve() has no overload without a UserShareAct; an act is built from one specific preview.
        val act = UserShareAct.forPreview(r1.preview, Instant.parse("2026-10-24T10:00:00Z"))
        val approved = v.approve(r1, act) as ApprovalResult.Approved
        assertEquals(r1.draft, approved.moment.draft)
        // An act for a different preview (the user then edited the text) is refused: nothing goes out on a stale approval.
        val r2 = ready(choices = Samples.choices("A different sentence about the same day."))
        val stale = v.approve(r2, act)
        assertEquals(listOf(PublishRefusal.PREVIEW_CHANGED), (stale as ApprovalResult.Refused).reasons)
    }

    @Test fun approvedMomentCanOnlyBeBuiltInsideTheValidator() {
        // Kotlin `internal` is public in bytecode, so the declaration itself is checked: only this module can build one, and only one file does.
        val dir = java.io.File(listOf("src/main/java", "app/src/main/java").first { java.io.File(it).isDirectory }, "com/riyo/app/domain/zone")
        assertTrue(dir.walkTopDown().any { it.extension == "kt" && it.readText().contains("class ApprovedZoneMoment internal constructor") })
        val ctorSites = dir.walkTopDown()
            .filter { it.extension == "kt" && Regex("""\bApprovedZoneMoment\(""").containsMatchIn(it.readText().replace(Regex("""(?m)^\s*(//|\*).*$"""), "")) }.map { it.name }.toList()
        assertEquals(listOf("ZonePublishValidator.kt"), ctorSites.filter { it != "ZoneModels.kt" })
    }

    @Test fun zt3_defaultsStripEverythingOptional() {
        val d = ready().draft
        assertNull(d.title); assertNull(d.feeling); assertTrue(d.valueTags.isEmpty()); assertNull(d.dayPart); assertNull(d.rating)
        assertEquals("exact date never; coarsened to the week", LocalDate.of(2026, 10, 19), d.week!!.weekStart) // 21 Oct 2026 is a Wednesday
        assertEquals(Samples.TEXT, d.text)
    }

    @Test fun zt3_tickedFieldsAreIncluded_andOnlyThose() {
        val d = ready(choices = ShareChoices(Samples.TEXT, includeTitle = true, includeFeeling = true, includeValueTags = true, includeDayPart = true, includeRating = true)).draft
        assertEquals("Evening walk", d.title); assertEquals("calm", d.feeling); assertEquals(listOf("rest"), d.valueTags); assertEquals(4, d.rating)
        // 08:30 UTC is 14:00 in Kolkata: the coarse part of day uses the injected zone.
        assertEquals(DayPart.EVENING, d.dayPart)
        assertNull(ready(choices = ShareChoices(Samples.TEXT, includeWeek = false)).draft.week)
    }

    @Test fun zt3_dayPartAndWeekUseTheInjectedZone_acrossMidnightAndWeekBoundary() {
        // Sunday 25 Oct 2026 23:30 UTC is Monday 26 Oct 05:00 in Kolkata: a different week.
        val at = Instant.parse("2026-10-25T23:30:00Z")
        assertEquals(LocalDate.of(2026, 10, 26), ready(Samples.memory(occurredAt = at)).draft.week!!.weekStart)
        val utc = ZonePublishValidator(ZoneId.of("UTC"))
        val d = (utc.prepare(Samples.memory(occurredAt = at), ShareChoices(Samples.TEXT, includeDayPart = true)) as PrepareResult.Ready).draft
        assertEquals(LocalDate.of(2026, 10, 19), d.week!!.weekStart)
        assertEquals(DayPart.EVENING, d.dayPart)
    }

    @Test fun zt3_peopleAndPlaceCanNeverBeTicked_noSuchChoiceExists() {
        val names = ShareChoices::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        assertTrue(names.none { it.contains("people", true) || it.contains("place", true) || it.contains("location", true) || it.contains("coord", true) })
        val outNames = ZoneMomentDraft::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.map { it.name }.toSet()
        assertEquals(setOf("text", "title", "feeling", "valueTags", "week", "dayPart", "rating"), outNames)
    }

    @Test fun sensitiveMemoryNeedsTheExtraConfirmLine() {
        val m = Samples.memory(sensitive = true)
        assertEquals(listOf(PublishRefusal.SENSITIVE_NOT_CONFIRMED), refusals(v.prepare(m, Samples.choices())))
        assertTrue(v.prepare(m, ShareChoices(Samples.TEXT, sensitiveConfirmed = true)) is PrepareResult.Ready)
    }

    @Test fun zt11_phoneEmailAndLinkAreHardStops() {
        assertEquals(listOf(PublishRefusal.BLOCKED_PHONE), refusals(v.prepare(Samples.memory(), Samples.choices("call me on +91 98765 43210 please"))))
        assertEquals(listOf(PublishRefusal.BLOCKED_EMAIL), refusals(v.prepare(Samples.memory(), Samples.choices("write to me at someone@example.com"))))
        assertEquals(listOf(PublishRefusal.BLOCKED_LINK), refusals(v.prepare(Samples.memory(), Samples.choices("see https://example.org/page"))))
        assertEquals(listOf(PublishRefusal.BLOCKED_LINK), refusals(v.prepare(Samples.memory(), Samples.choices("see www.example.org"))))
    }

    @Test fun zt11_namesAndHandlesAreWarnings_withTheMatchedRange_andNothingIsKept() {
        val r = ready(choices = Samples.choices("Asha and I sat at Lodhi Garden, ping @quietone later"))
        val kinds = r.warnings.map { it.kind }
        assertTrue(WarningKind.PERSON_NAME in kinds && WarningKind.PLACE_LABEL in kinds && WarningKind.HANDLE in kinds)
        val asha = r.warnings.first { it.kind == WarningKind.PERSON_NAME }
        assertEquals("Asha", "Asha and I sat at Lodhi Garden, ping @quietone later".substring(asha.start, asha.end))
        // Pure: same input, same output; the validator holds no mutable state.
        assertEquals(r.warnings, ready(choices = Samples.choices("Asha and I sat at Lodhi Garden, ping @quietone later")).warnings)
        assertTrue(ZonePublishValidator::class.java.declaredFields.filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) }.none { !java.lang.reflect.Modifier.isFinal(it.modifiers) })
    }

    @Test fun longDigitRunsWarn_butAreNotPhones() {
        val r = ready(choices = Samples.choices("my order was 123456 last week"))
        assertTrue(r.warnings.any { it.kind == WarningKind.LONG_DIGITS })
    }

    @Test fun previewCarriesTheFixedNotices() {
        val p = ready().preview
        assertTrue(PreviewNotice.PEOPLE_DID_NOT_AGREE in p.notices && PreviewNotice.CANNOT_BE_RECALLED in p.notices)
        assertEquals(ready().preview.digest, p.digest)
        assertFalse(ready().preview.digest == ready(choices = Samples.choices("different")).preview.digest)
    }
}
