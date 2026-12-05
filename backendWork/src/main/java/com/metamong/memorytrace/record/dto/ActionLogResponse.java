package com.metamong.memorytrace.record.dto;

import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.SessionAction;
import java.time.LocalDateTime;

/** 타임라인 한 줄. actionId·dedupKey·requestId·clueId는 보내지 않는다 (docs/backend_design.md 4.14). */
public record ActionLogResponse(
        ActionType actionType,
        String clueName,
        String suspectName,
        ActionResult result,
        int scoreDelta,
        LocalDateTime createdAt) {

    public static ActionLogResponse of(SessionAction action) {
        return new ActionLogResponse(
                action.getActionType(),
                action.getClue() == null ? null : action.getClue().getName(),
                action.getCaseSuspect() == null ? null : action.getCaseSuspect().getPokemon().getNameKo(),
                action.getResult(),
                action.getScoreDelta(),
                action.getCreatedAt());
    }
}
