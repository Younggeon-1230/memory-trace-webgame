package com.metamong.memorytrace.game.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.metamong.memorytrace.game.entity.ActionResult;
import java.util.List;

/**
 * 게임 행동 응답. rebuttalText, newClueIds, inferredClueIds, bonusAwarded는 해당 없으면 필드를 생략한다
 * (docs/backend_design.md 4.0). 엔티티를 담지 않으며, requestId·dedupKey 같은 처리용 값은 보내지 않는다.
 */
public record ActionResponse(
        ActionResult result,
        int scoreDelta,
        String message,
        @JsonInclude(JsonInclude.Include.NON_NULL) String rebuttalText,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Long> newClueIds,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<Long> inferredClueIds,
        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean bonusAwarded,
        GameStateResponse state) {

    /** 새 단서를 얻은 조사 */
    public static ActionResponse investigated(String message, Long clueId, List<Long> inferredClueIds,
                                              GameStateResponse state) {
        return new ActionResponse(ActionResult.SUCCESS, 0, message, null, List.of(clueId),
                List.copyOf(inferredClueIds), null, state);
    }

    /** 판정한 배제. rebuttalText는 FAIL이고 단서에 반박 문구가 있을 때만 담는다. */
    public static ActionResponse excluded(ActionResult result, int scoreDelta, String message, String rebuttalText,
                                          GameStateResponse state) {
        return new ActionResponse(result, scoreDelta, message, rebuttalText, null, null, null, state);
    }

    /** 판정한 지목. bonusAwarded는 SUCCESS일 때만 담는다. */
    public static ActionResponse accused(ActionResult result, int scoreDelta, String message, Boolean bonusAwarded,
                                         GameStateResponse state) {
        return new ActionResponse(result, scoreDelta, message, null, null, null, bonusAwarded, state);
    }

    /** 규칙상 처리할 수 없는 행동. 선택 필드는 모두 생략한다. */
    public static ActionResponse rejected(String message, GameStateResponse state) {
        return new ActionResponse(ActionResult.REJECTED, 0, message, null, null, null, null, state);
    }
}
