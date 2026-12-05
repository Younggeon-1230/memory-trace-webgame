package com.metamong.memorytrace.record.dto;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.game.entity.Grade;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import java.time.LocalDateTime;

/** 내 수사 한 건. 두 단서 수는 현장(SCENE) 단서만 센다. 진행 중이면 grade와 endedAt은 null */
public record SessionRecordResponse(
        Long sessionId,
        String caseCode,
        String title,
        SessionStatus status,
        int score,
        Grade grade,
        int wrongExclusionCount,
        int collectedClueCount,
        int totalSceneClueCount,
        LocalDateTime startedAt,
        LocalDateTime endedAt) {

    public static SessionRecordResponse of(PlaySession session, int collectedClueCount, int totalSceneClueCount) {
        CaseFile caseFile = session.getCaseFile();
        return new SessionRecordResponse(session.getId(), caseFile.getCaseCode(), caseFile.getTitle(),
                session.getStatus(), session.getScore(), session.getGrade(), session.getWrongExclusionCount(),
                collectedClueCount, totalSceneClueCount, session.getStartedAt(), session.getEndedAt());
    }
}
