package com.riyo.app.domain

import com.riyo.app.domain.engine.LearningExplainer
import com.riyo.app.domain.model.BehaviorSnapshot
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningExplainerTest {
    @Test fun explainsLowering() {
        val s = LearningExplainer.describe(BehaviorSnapshot(dismissed = 14, opened = 2))
        assertTrue(s, s.startsWith("Ranked lower"))
        assertTrue(s, s.contains("opened 2 and swiped away 14"))
    }

    @Test fun explainsRaising() {
        val s = LearningExplainer.describe(BehaviorSnapshot(opened = 10, useful = 2))
        assertTrue(s, s.startsWith("Ranked higher"))
    }

    @Test fun saysWhenItIsStillLearning() {
        val s = LearningExplainer.describe(BehaviorSnapshot(opened = 1, dismissed = 1))
        assertTrue(s, s.startsWith("Still learning: 2 of 5"))
    }
}
