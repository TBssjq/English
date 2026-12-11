package com.ssjq.english.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyPaceMatcherTest {

    @Test
    fun fastAndAccurateMatchesChallengeQuiz() {
        val match = StudyPaceMatcher.match(averageDurationMs = 1_800L, accuracy = 0.9)
        assertEquals(StudyPaceMatcher.FeatureKind.CHALLENGE_QUIZ, match.kind)
        assertTrue(match.actionLabel.isNotBlank())
    }

    @Test
    fun fastButInaccurateMatchesExampleContext() {
        val match = StudyPaceMatcher.match(averageDurationMs = 1_200L, accuracy = 0.3)
        assertEquals(StudyPaceMatcher.FeatureKind.EXAMPLE_CONTEXT, match.kind)
    }

    @Test
    fun slowButAccurateMatchesMnemonicBoost() {
        val match = StudyPaceMatcher.match(averageDurationMs = 6_000L, accuracy = 0.85)
        assertEquals(StudyPaceMatcher.FeatureKind.MNEMONIC_BOOST, match.kind)
    }

    @Test
    fun slowAndInaccurateMatchesFocusBreakthrough() {
        val match = StudyPaceMatcher.match(averageDurationMs = 9_000L, accuracy = 0.2)
        assertEquals(StudyPaceMatcher.FeatureKind.FOCUS_BREAKTHROUGH, match.kind)
    }

    @Test
    fun fastThresholdIsExclusive() {
        val below = StudyPaceMatcher.match(
            averageDurationMs = StudyPaceMatcher.FAST_THRESHOLD_MS - 1,
            accuracy = 1.0,
        )
        assertEquals(StudyPaceMatcher.FeatureKind.CHALLENGE_QUIZ, below.kind)
        val atThreshold = StudyPaceMatcher.match(
            averageDurationMs = StudyPaceMatcher.FAST_THRESHOLD_MS,
            accuracy = 1.0,
        )
        assertEquals(StudyPaceMatcher.FeatureKind.MNEMONIC_BOOST, atThreshold.kind)
    }

    @Test
    fun highAccuracyThresholdIsInclusive() {
        val atThreshold = StudyPaceMatcher.match(
            averageDurationMs = 1_000L,
            accuracy = StudyPaceMatcher.HIGH_ACCURACY,
        )
        assertEquals(StudyPaceMatcher.FeatureKind.CHALLENGE_QUIZ, atThreshold.kind)
    }

    @Test
    fun zeroAccuracyIsAllowed() {
        val match = StudyPaceMatcher.match(averageDurationMs = 5_000L, accuracy = 0.0)
        assertEquals(StudyPaceMatcher.FeatureKind.FOCUS_BREAKTHROUGH, match.kind)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeDurationIsRejected() {
        StudyPaceMatcher.match(averageDurationMs = -1L, accuracy = 0.5)
    }

    @Test(expected = IllegalArgumentException::class)
    fun accuracyAboveOneIsRejected() {
        StudyPaceMatcher.match(averageDurationMs = 1_000L, accuracy = 1.2)
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeAccuracyIsRejected() {
        StudyPaceMatcher.match(averageDurationMs = 1_000L, accuracy = -0.1)
    }
}
