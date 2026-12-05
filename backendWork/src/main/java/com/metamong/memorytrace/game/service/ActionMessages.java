package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.entity.ActionResult;
import java.util.List;

/** 게임 행동의 응답 문구. 조사 결과 문구는 프론트의 mock 서버와 같다. 최초 처리와 재생이 같이 쓴다. */
final class ActionMessages {

    static final String INVESTIGATED = "새 단서를 수첩에 기록했습니다.";
    static final String INFERRED = "단서를 기록했습니다. 모은 단서에서 새로운 추론이 떠올랐습니다!";
    static final String ALREADY_INVESTIGATED = "이미 조사한 곳입니다.";

    static final String CLUE_NOT_COLLECTED = "아직 수집하지 않은 단서입니다.";
    static final String SUSPECT_NOT_ACTIVE = "이미 용의선상에서 빠진 용의자입니다.";
    static final String ALREADY_SUBMITTED = "이미 제출한 추리입니다.";

    static final String ACCUSE_NOT_ACTIVE = "용의선상에 남아 있는 용의자만 지목할 수 있습니다.";
    static final String SECOND_MISS = "두 번째 지목도 빗나갔습니다. 수사는 실패로 끝났습니다.";

    private ActionMessages() {
    }

    /** 판정한 지목(SUCCESS·FAIL)의 문구. 마지막 회차의 오답은 수사 실패를 알린다. */
    static String accused(ActionResult result, String pokemonName, String dedupKey) {
        if (result == ActionResult.SUCCESS) {
            return "메타몽이 변신했던 모습은 " + pokemonName + "였습니다!";
        }
        return ("ACC:" + ScorePolicy.MAX_ACCUSATIONS).equals(dedupKey)
                ? SECOND_MISS
                : pokemonName + "은(는) 메타몽이 아니었습니다.";
    }

    /** 판정한 배제(SUCCESS·FAIL)의 문구 */
    static String excluded(ActionResult result, String pokemonName) {
        return result == ActionResult.SUCCESS
                ? pokemonName + "은(는) 이 증거와 모순됩니다. 용의선상에서 배제했습니다."
                : "이 증거로는 " + pokemonName + "을(를) 배제할 수 없습니다.";
    }

    /** 성공한 조사의 문구. 그 조사로 생긴 추론이 있는지에 따라 다르다. */
    static String investigated(List<Long> inferredClueIds) {
        return inferredClueIds.isEmpty() ? INVESTIGATED : INFERRED;
    }
}
