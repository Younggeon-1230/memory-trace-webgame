package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 게임 행동의 흐름. 일부러 @Transactional을 붙이지 않는다. 재생은 행동 트랜잭션이 끝난 뒤에 불러야 한다
 * (docs/backend_design.md 6.1). 서로 다른 세션의 같은 requestId가 동시에 와서 생기는 UNIQUE 충돌은
 * 2-3에서 처리하며, 지금은 늦은 요청이 롤백되고 500이 된다.
 */
@Component
@RequiredArgsConstructor
public class GameActionFacade {

    private final InvestigationService investigationService;
    private final ActionReplayService actionReplayService;

    public ActionResponse investigate(Long userId, Long sessionId, InvestigationRequest request) {
        return execute(ActionCommand.investigate(userId, sessionId, request.requestId(), request.clueId()),
                investigationService::investigate);
    }

    private ActionResponse execute(ActionCommand command, Function<ActionCommand, ActionOutcome> action) {
        ActionOutcome outcome = action.apply(command);
        if (outcome instanceof ActionOutcome.Completed completed) {
            return completed.response();
        }
        return actionReplayService.replay(command);
    }
}
