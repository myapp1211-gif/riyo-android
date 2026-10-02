package com.riyo.app.domain

import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.domain.model.BehaviorSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningExplainerTest {
    @Test fun explainsLowering() {
        val s = LearningExplainer.describe(BehaviorSnapshot(notUseful = 5, opened = 2, dismissed = 14))
        assertTrue(s, s.startsWith("Ranked lower"))
        assertTrue(s, s.contains("opened 2 and marked 5 not useful"))
        assertTrue("swipes are not learning (Decision 2)", !s.contains("swiped"))
    }

    @Test fun explainsRaising() {
        val s = LearningExplainer.describe(BehaviorSnapshot(opened = 10, useful = 2))
        assertTrue(s, s.startsWith("Ranked higher"))
    }

    @Test fun saysWhenItIsStillLearning() {
        val s = LearningExplainer.describe(BehaviorSnapshot(opened = 1, useful = 1, dismissed = 9, handled = 9))
        assertTrue(s, s.startsWith("Still learning: 2 of 5"))
    }
}
