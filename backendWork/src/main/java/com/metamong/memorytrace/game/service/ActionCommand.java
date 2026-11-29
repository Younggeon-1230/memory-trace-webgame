package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.entity.ActionType;
import java.util.Objects;

/**
 * 클라이언트가 요청한 행동 하나. 엔티티가 아닌 ID만 담는다(잠금 전에 세션을 읽지 않기 위해).
 * 행동 종류마다 정해진 대상만 가질 수 있다. 서버가 만드는 INFER는 명령이 될 수 없다.
 * 이 값들은 requestId 재전송의 일치 검사에도 쓴다 (docs/backend_design.md 6.6).
 *
 * @param requestId 소문자로 정규화한 UUID v4
 */
public record ActionCommand(Long userId, Long sessionId, String requestId, ActionType actionType,
                            Long clueId, Long caseSuspectId) {

    public ActionCommand {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(actionType, "actionType");
        boolean validTargets = switch (actionType) {
            case INVESTIGATE -> clueId != null && caseSuspectId == null;
            case EXCLUDE -> clueId != null && caseSuspectId != null;
            case ACCUSE -> clueId == null && caseSuspectId != null;
            case INFER -> false;
        };
        if (!validTargets) {
            // 입력 오류가 아니라 서버 코드의 잘못이다
            throw new IllegalArgumentException("행동 종류와 대상의 조합이 올바르지 않습니다: " + actionType);
        }
    }

    public static ActionCommand investigate(Long userId, Long sessionId, String requestId, Long clueId) {
        return new ActionCommand(userId, sessionId, requestId, ActionType.INVESTIGATE, clueId, null);
    }

    public static ActionCommand exclude(Long userId, Long sessionId, String requestId, Long clueId,
                                        Long caseSuspectId) {
        return new ActionCommand(userId, sessionId, requestId, ActionType.EXCLUDE, clueId, caseSuspectId);
    }

    public static ActionCommand accuse(Long userId, Long sessionId, String requestId, Long caseSuspectId) {
        return new ActionCommand(userId, sessionId, requestId, ActionType.ACCUSE, null, caseSuspectId);
    }
}
