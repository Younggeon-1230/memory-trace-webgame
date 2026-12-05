package com.metamong.memorytrace.record.dto;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.game.entity.Grade;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** 사건별 내 기록 요약. 모든 값은 끝난 수사 기준이다 (docs/backend_design.md 4.13). */
public record CaseRecordSummaryResponse(
        Long caseId,
        String caseCode,
        String title,
        int playCount,
        int solvedCount,
        Grade bestGrade,
        Integer bestScore,
        LocalDateTime lastPlayedAt) {

    /** 사건 목록과 같은 기준: 해결한 수사 중 점수가 가장 높은 것, 동점이면 먼저 만든 것 */
    private static final Comparator<PlaySession> BEST_FIRST =
            Comparator.comparingInt(PlaySession::getScore).reversed().thenComparing(PlaySession::getId);

    /** @param mine 이 사건의 내 수사 전부(진행 중 포함) */
    public static CaseRecordSummaryResponse of(CaseFile caseFile, List<PlaySession> mine) {
        List<PlaySession> ended = mine.stream()
                .filter(session -> session.getStatus() != SessionStatus.IN_PROGRESS)
                .toList();
        List<PlaySession> solved = ended.stream()
                .filter(session -> session.getStatus() == SessionStatus.SOLVED)
                .toList();
        Optional<PlaySession> best = solved.stream().min(BEST_FIRST);
        return new CaseRecordSummaryResponse(caseFile.getId(), caseFile.getCaseCode(), caseFile.getTitle(),
                ended.size(), solved.size(),
                best.map(PlaySession::getGrade).orElse(null),
                best.map(PlaySession::getScore).orElse(null),
                ended.stream()
                        .map(PlaySession::getEndedAt)
                        .filter(Objects::nonNull)
                        .max(Comparator.naturalOrder())
                        .orElse(null));
    }
}
