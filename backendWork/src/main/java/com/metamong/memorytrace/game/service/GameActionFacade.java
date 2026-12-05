package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.dto.AccusationRequest;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.ExclusionRequest;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.logging.LogGameAction;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 게임 행동의 흐름. 일부러 @Transactional을 붙이지 않는다. 재생은 행동 트랜잭션이 끝난 뒤에 불러야 한다
 * (docs/backend_design.md 6.1, 6.8).
 */
@Component
@RequiredArgsConstructor
public class GameActionFacade {

    private final InvestigationService investigationService;
    private final ExclusionService exclusionService;
    private final AccusationService accusationService;
    private final ActionReplayService actionReplayService;

    @LogGameAction(ActionType.INVESTIGATE)
    public ActionResponse investigate(Long userId, Long sessionId, InvestigationRequest request) {
        return execute(ActionCommand.investigate(userId, sessionId, request.requestId(), request.clueId()),
                investigationService::investigate);
    }

    @LogGameAction(ActionType.EXCLUDE)
    public ActionResponse exclude(Long userId, Long sessionId, ExclusionRequest request) {
        return execute(ActionCommand.exclude(userId, sessionId, request.requestId(), request.clueId(),
                request.caseSuspectId()), exclusionService::exclude);
    }

    @LogGameAction(ActionType.ACCUSE)
    public ActionResponse accuse(Long userId, Long sessionId, AccusationRequest request) {
        return execute(ActionCommand.accuse(userId, sessionId, request.requestId(), request.caseSuspectId()),
                accusationService::accuse);
    }

    private ActionResponse execute(ActionCommand command, Function<ActionCommand, ActionOutcome> action) {
        ActionOutcome outcome;
        try {
            outcome = action.apply(command);
        } catch (DataIntegrityViolationException conflict) {
            // 예외가 서비스 프록시 밖으로 나왔으므로 행동 트랜잭션은 롤백까지 끝났다.
            // 서로 다른 세션의 같은 requestId는 잠금이 달라 여기까지 올 수 있다.
            // 어느 제약인지는 해석하지 않고, 같은 requestId의 기록이 있는지만 본다. 없으면 원래 예외다
            return actionReplayService.replayIfRecorded(command).orElseThrow(() -> conflict);
        }
        if (outcome instanceof ActionOutcome.Completed completed) {
            return completed.response();
        }
        return actionReplayService.replay(command);
    }
}
