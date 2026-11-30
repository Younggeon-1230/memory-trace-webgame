package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.entity.Grade;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.entity.SuspectStatus;
import java.util.Collection;

/** 점수·지목·등급 규칙의 상수와 계산 (docs/backend_design.md 6.10). 상태를 바꾸지 않는 계산만 한다. */
public final class ScorePolicy {

    public static final int START_SCORE = 100;
    public static final int MAX_ACCUSATIONS = 2;
    public static final int WRONG_EXCLUSION_PENALTY = 10;
    public static final int WRONG_ACCUSATION_PENALTY = 30;
    public static final int ALL_EXCLUDED_BONUS = 10;
    /** 보너스를 받으려면 증거로 배제해야 하는 오답 용의자 수 */
    public static final int WRONG_SUSPECTS = 3;
    public static final int GRADE_A_MIN_SCORE = 80;

    private ScorePolicy() {
    }

    /** 틀린 배제의 점수 변화. 점수는 0 아래로 내려가지 않으므로 실제로 깎이는 값이다. */
    public static int wrongExclusionDelta(int currentScore) {
        return -Math.min(WRONG_EXCLUSION_PENALTY, currentScore);
    }

    /** 틀린 지목의 점수 변화. 실제로 깎이는 값이다. */
    public static int wrongAccusationDelta(int currentScore) {
        return -Math.min(WRONG_ACCUSATION_PENALTY, currentScore);
    }

    /**
     * 정답 지목 시점의 보너스 조건. 틀린 지목으로 빠진 용의자는 증거로 배제한 것이 아니다.
     *
     * @param wrongSuspects 정답이 아닌 용의자들의 상태
     */
    public static boolean isBonusEligible(Collection<SuspectStatus> wrongSuspects) {
        return wrongSuspects.size() == WRONG_SUSPECTS
                && wrongSuspects.stream().allMatch(status -> status == SuspectStatus.EXCLUDED_BY_EVIDENCE);
    }

    public static int bonusDelta(boolean eligible) {
        return eligible ? ALL_EXCLUDED_BONUS : 0;
    }

    /** 기록에 남는 최종 점수. 실패한 수사는 0점이다. */
    public static int finalScore(SessionStatus status, int score) {
        return status == SessionStatus.FAILED ? 0 : score;
    }

    /**
     * @param finalScore      보너스를 더한 최종 점수
     * @param accusationCount 정답 지목까지 포함한 지목 횟수
     * @return 해결하지 못한 수사는 null
     */
    public static Grade grade(SessionStatus status, int finalScore, int wrongExclusionCount, int accusationCount,
                              boolean bonusAwarded) {
        if (status != SessionStatus.SOLVED) {
            return null;
        }
        if (wrongExclusionCount == 0 && accusationCount == 1 && bonusAwarded) {
            return Grade.S;
        }
        return finalScore >= GRADE_A_MIN_SCORE ? Grade.A : Grade.B;
    }
}
