package com.metamong.memorytrace.game.dto;

import com.metamong.memorytrace.game.entity.Grade;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.entity.SuspectStatus;
import java.time.LocalDateTime;
import java.util.List;

/** 끝난 수사의 결과. 정답과 진상이 나가는 유일한 응답이다 (docs/backend_design.md 4.11). */
public record SessionResultResponse(
        Long sessionId,
        Long caseId,
        String caseCode,
        String title,
        SessionStatus status,
        int score,
        Grade grade,
        boolean bonusAwarded,
        int wrongExclusionCount,
        int accusationCount,
        Answer answer,
        String truthText,
        String motiveText,
        String twistText,
        List<ExclusionSummaryDto> exclusions,
        LocalDateTime startedAt,
        LocalDateTime endedAt) {

    public record Answer(Integer pokemonId, String nameKo, String spritePath) {
    }

    /** 정답이 아닌 용의자 한 명. 증거로 배제하지 않았으면 basisClueName은 null */
    public record ExclusionSummaryDto(Long caseSuspectId, String nameKo, SuspectStatus status,
                                      String basisClueName) {
    }
}
