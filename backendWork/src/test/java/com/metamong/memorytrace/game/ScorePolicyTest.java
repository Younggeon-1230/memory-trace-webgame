package com.metamong.memorytrace.game;

import static com.metamong.memorytrace.game.entity.SuspectStatus.ACTIVE;
import static com.metamong.memorytrace.game.entity.SuspectStatus.ELIMINATED_BY_WRONG_ACCUSATION;
import static com.metamong.memorytrace.game.entity.SuspectStatus.EXCLUDED_BY_EVIDENCE;
import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.game.entity.Grade;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.service.ScorePolicy;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 점수·등급 계산 (docs/backend_design.md 6.10, 9.1). */
class ScorePolicyTest {

    @ParameterizedTest(name = "점수 {0}: 오배제 {1}, 오지목 {2}")
    @CsvSource({"100, -10, -30", "30, -10, -30", "29, -10, -29", "10, -10, -10", "9, -9, -9", "0, 0, 0"})
    void penaltiesStopAtZero(int score, int exclusionDelta, int accusationDelta) {
        assertThat(ScorePolicy.wrongExclusionDelta(score)).isEqualTo(exclusionDelta);
        assertThat(ScorePolicy.wrongAccusationDelta(score)).isEqualTo(accusationDelta);
    }

    @Test
    @DisplayName("보너스는 오답 3명이 모두 증거로 배제된 경우에만 +10")
    void bonusNeedsEveryWrongSuspectExcludedByEvidence() {
        assertThat(ScorePolicy.isBonusEligible(
                List.of(EXCLUDED_BY_EVIDENCE, EXCLUDED_BY_EVIDENCE, EXCLUDED_BY_EVIDENCE))).isTrue();
        assertThat(ScorePolicy.isBonusEligible(
                List.of(EXCLUDED_BY_EVIDENCE, EXCLUDED_BY_EVIDENCE, ACTIVE))).isFalse();
        assertThat(ScorePolicy.isBonusEligible(
                List.of(EXCLUDED_BY_EVIDENCE, EXCLUDED_BY_EVIDENCE, ELIMINATED_BY_WRONG_ACCUSATION))).isFalse();
        assertThat(ScorePolicy.isBonusEligible(List.of())).isFalse();
        assertThat(ScorePolicy.isBonusEligible(List.of(EXCLUDED_BY_EVIDENCE, EXCLUDED_BY_EVIDENCE))).isFalse();
        assertThat(ScorePolicy.bonusDelta(true)).isEqualTo(10);
        assertThat(ScorePolicy.bonusDelta(false)).isZero();
    }

    @ParameterizedTest(name = "점수 {0}, 오배제 {1}, 지목 {2}회, 보너스 {3} → {4}")
    @CsvSource({
            "110, 0, 1, true,  S",
            // S의 조건이 하나라도 빠지면 점수로 나눈다
            "100, 0, 1, false, A",
            "100, 1, 1, true,  A",
            "80,  0, 2, true,  A",
            "80,  2, 1, false, A",
            "79,  1, 1, true,  B",
            "70,  0, 2, false, B",
            "0,   9, 2, false, B"})
    void gradesOfSolvedCases(int score, int wrongExclusions, int accusations, boolean bonus, Grade grade) {
        assertThat(ScorePolicy.grade(SessionStatus.SOLVED, score, wrongExclusions, accusations, bonus))
                .isEqualTo(grade);
    }

    @Test
    @DisplayName("등급의 80점은 보너스를 더한 점수로 본다")
    void bonusCountsTowardTheGrade() {
        int beforeBonus = 70;
        int finalScore = beforeBonus + ScorePolicy.bonusDelta(true);

        assertThat(ScorePolicy.grade(SessionStatus.SOLVED, finalScore, 0, 2, true)).isEqualTo(Grade.A);
        assertThat(ScorePolicy.grade(SessionStatus.SOLVED, beforeBonus, 0, 2, false)).isEqualTo(Grade.B);
    }

    @Test
    @DisplayName("실패한 수사는 0점에 등급이 없고, 진행 중에도 등급이 없다")
    void failedAndInProgress() {
        assertThat(ScorePolicy.finalScore(SessionStatus.FAILED, 40)).isZero();
        assertThat(ScorePolicy.finalScore(SessionStatus.SOLVED, 40)).isEqualTo(40);
        assertThat(ScorePolicy.finalScore(SessionStatus.IN_PROGRESS, 40)).isEqualTo(40);
        assertThat(ScorePolicy.grade(SessionStatus.FAILED, 0, 0, 2, false)).isNull();
        assertThat(ScorePolicy.grade(SessionStatus.IN_PROGRESS, 100, 0, 0, false)).isNull();
    }
}
