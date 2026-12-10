package com.luma.camera.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SubjectTargetLockTest {
    private fun subject(left: Double, label: String = "Cup", confidence: Double = 0.9) =
        DetectedSubjectInput(left, 0.30, left + 0.18, 0.62, label, confidence)

    @Test fun acquiresFirstReliableCandidateImmediately() {
        val candidate = subject(0.20)
        val decision = SubjectTargetLock.update(SubjectTargetLock.State(), candidate)
        assertEquals(candidate, decision.subject)
        assertFalse(decision.switchPending)
    }

    @Test fun nearbyMotionUpdatesTheIncumbentWithoutSwitchDelay() {
        val initial = subject(0.20)
        val moved = subject(0.28)
        val state = SubjectTargetLock.State(lockedSubject = initial)
        val decision = SubjectTargetLock.update(state, moved)
        assertEquals(moved, decision.subject)
        assertFalse(decision.switchPending)
    }

    @Test fun nearbyButNonOverlappingObjectMustPassSwitchConfirmation() {
        val incumbent = subject(0.20, "Cup")
        val adjacentObject = subject(0.40, "Spoon")
        val decision = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = incumbent), adjacentObject
        )
        assertEquals(incumbent, decision.subject)
        assertTrue(decision.switchPending)
        assertEquals(1, decision.state.challengerFrames)
    }


    @Test fun suddenSameLabelScaleExplosionMustBeConfirmedBeforeReplacingLock() {
        val incumbent = DetectedSubjectInput(0.41, 0.38, 0.59, 0.62, "Coffee cup", 0.92)
        val enlarged = DetectedSubjectInput(0.275, 0.20, 0.725, 0.80, "Coffee cup", 0.96)
        var state = SubjectTargetLock.State(lockedSubject = incumbent)

        val first = SubjectTargetLock.update(state, enlarged)
        assertEquals(incumbent, first.subject)
        assertTrue(first.switchPending)
        assertEquals(1, first.state.challengerFrames)
        state = first.state

        val second = SubjectTargetLock.update(state, enlarged)
        assertEquals(incumbent, second.subject)
        assertEquals(2, second.state.challengerFrames)
        state = second.state

        val confirmed = SubjectTargetLock.update(state, enlarged)
        assertEquals(enlarged, confirmed.subject)
        assertFalse(confirmed.switchPending)
    }

    @Test fun overlappingButSemanticallyDifferentObjectMustPassSwitchConfirmation() {
        val cup = subject(0.20, "Coffee cup")
        val spoon = subject(0.20, "Spoon")
        val decision = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = cup), spoon
        )
        assertEquals(cup, decision.subject)
        assertTrue(decision.switchPending)
        assertEquals(1, decision.state.challengerFrames)
    }

    @Test fun distantBackgroundCandidateCannotReplaceTargetOnOneFrame() {
        val incumbent = subject(0.18, "Cup")
        val background = subject(0.72, "Table", 0.99)
        val decision = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = incumbent), background
        )
        assertEquals(incumbent, decision.subject)
        assertTrue(decision.switchPending)
        assertEquals(1, decision.state.challengerFrames)
    }

    @Test fun challengerMustRemainSpatiallyConsistentAcrossConsecutiveFrames() {
        val incumbent = subject(0.18)
        val challenger = subject(0.72, "Cup")
        var state = SubjectTargetLock.State(lockedSubject = incumbent)
        repeat(2) {
            val decision = SubjectTargetLock.update(state, challenger)
            assertEquals(incumbent, decision.subject)
            assertTrue(decision.switchPending)
            state = decision.state
        }
        val confirmed = SubjectTargetLock.update(state, challenger)
        assertEquals(challenger, confirmed.subject)
        assertFalse(confirmed.switchPending)
        assertEquals(challenger, confirmed.state.lockedSubject)
    }

    @Test fun alternatingDistantCandidatesNeverStealTheLock() {
        val incumbent = subject(0.18)
        var state = SubjectTargetLock.State(lockedSubject = incumbent)
        repeat(6) { index ->
            val candidate = if (index % 2 == 0) subject(0.70, "Table") else subject(0.50, "Lamp")
            val decision = SubjectTargetLock.update(state, candidate)
            assertEquals(incumbent, decision.subject)
            state = decision.state
        }
        assertEquals(incumbent, state.lockedSubject)
    }

    @Test fun alternatingSemanticChallengersAtSamePositionDoNotAccumulateConfirmations() {
        val incumbent = subject(0.18, "Coffee cup")
        var state = SubjectTargetLock.State(lockedSubject = incumbent)
        val labels = listOf("Spoon", "Lamp", "Spoon", "Lamp", "Spoon")
        labels.forEach { label ->
            val candidate = subject(0.72, label)
            val decision = SubjectTargetLock.update(state, candidate)
            assertEquals(incumbent, decision.subject)
            assertTrue(decision.switchPending)
            assertEquals(1, decision.state.challengerFrames)
            state = decision.state
        }
        assertEquals(incumbent, state.lockedSubject)
    }

    @Test fun weakDetectionCannotAcquireOrMoveTheLockedSubject() {
        val weak = subject(0.72, "Table", 0.12)
        val emptyDecision = SubjectTargetLock.update(SubjectTargetLock.State(), weak)
        assertNull(emptyDecision.subject)
        val incumbent = subject(0.18)
        val retained = SubjectTargetLock.update(SubjectTargetLock.State(lockedSubject = incumbent), weak)
        assertEquals(incumbent, retained.subject)
        assertEquals(1, retained.state.missedFrames)
        assertNull(retained.state.challenger)
    }

    @Test fun malformedBoxIsTreatedAsMissRatherThanTarget() {
        val malformed = DetectedSubjectInput(0.8, 0.7, 0.2, 0.1, "Cup", 0.99)
        val decision = SubjectTargetLock.update(SubjectTargetLock.State(), malformed)
        assertNull(decision.subject)
        assertNull(decision.state.lockedSubject)
    }

    @Test fun briefMissesRetainLockButSustainedMissesReleaseIt() {
        val incumbent = subject(0.18)
        val firstMiss = SubjectTargetLock.update(SubjectTargetLock.State(lockedSubject = incumbent), null)
        assertEquals(incumbent, firstMiss.subject)
        val secondMiss = SubjectTargetLock.update(firstMiss.state, null)
        assertEquals(incumbent, secondMiss.subject)
        val thirdMiss = SubjectTargetLock.update(secondMiss.state, null)
        assertNull(thirdMiss.subject)
        assertNull(thirdMiss.state.lockedSubject)
    }

    @Test fun sameSubjectReacquiredAfterBriefMissesKeepsExistingLock() {
        val incumbent = subject(0.20, "Coffee cup")
        val moved = subject(0.25, "Coffee cup")
        val firstMiss = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = incumbent), null
        )
        val secondMiss = SubjectTargetLock.update(firstMiss.state, null)
        assertEquals(incumbent, secondMiss.subject)

        val reacquired = SubjectTargetLock.update(secondMiss.state, moved)
        assertEquals(moved, reacquired.subject)
        assertFalse(reacquired.switchPending)
        assertEquals(0, reacquired.state.missedFrames)
        assertNull(reacquired.state.challenger)
    }

    @Test fun newSubjectCanAcquireImmediatelyAfterOldLockIsReleased() {
        val incumbent = subject(0.20, "Coffee cup")
        val firstMiss = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = incumbent), null
        )
        val secondMiss = SubjectTargetLock.update(firstMiss.state, null)
        val released = SubjectTargetLock.update(secondMiss.state, null)
        assertNull(released.subject)

        val next = subject(0.72, "Building")
        val acquired = SubjectTargetLock.update(released.state, next)
        assertEquals(next, acquired.subject)
        assertFalse(acquired.switchPending)
    }

    @Test fun confirmedNewTargetCanReplaceIncumbentAfterRepeatedEvidence() {
        val incumbent = subject(0.18)
        val next = subject(0.72, "Building")
        var state = SubjectTargetLock.State(lockedSubject = incumbent)
        repeat(3) { state = SubjectTargetLock.update(state, next).state }
        val final = SubjectTargetLock.update(state, next)
        assertNotNull(final.subject)
        assertEquals(next, final.subject)
    }

    @Test fun equivalentMultiWordLabelsRemainLockedAcrossWhitespaceVariation() {
        val incumbent = DetectedSubjectInput(0.20, 0.30, 0.48, 0.62, "Coffee cup", 0.90)
        val sameSubject = DetectedSubjectInput(0.21, 0.30, 0.49, 0.62, "Coffee   cup", 0.88)
        val decision = SubjectTargetLock.update(
            SubjectTargetLock.State(lockedSubject = incumbent),
            sameSubject
        )
        assertEquals(sameSubject, decision.subject)
        assertFalse(decision.switchPending)
        assertEquals(0, decision.state.challengerFrames)
    }

}
