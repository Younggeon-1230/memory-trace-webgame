package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.common.error.InvalidRequestException;
import com.metamong.memorytrace.common.error.NotSessionOwnerException;
import com.metamong.memorytrace.common.error.ResourceNotFoundException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.repository.PlaySessionRepository;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 이미 처리한 requestId의 결과를 돌려준다 (docs/backend_design.md 6.6). 읽기만 한다.
 * 행동 서비스와 다른 빈이어야 트랜잭션이 적용되며, 행동 트랜잭션이 끝난 뒤에 부른다.
 */
@Service
@RequiredArgsConstructor
public class ActionReplayService {

    private final PlaySessionRepository playSessionRepository;
    private final SessionActionRepository sessionActionRepository;
    private final GameStateAssembler assembler;

    /**
     * 검사 순서는 고정이다: 경로의 세션 존재(404) → 소유자(403) → 저장된 행이 이번 요청과 같음(400).
     * 진행 중 여부와 사건의 검증 상태는 보지 않는다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public ActionResponse replay(ActionCommand command) {
        SessionAction action = sessionActionRepository.findByRequestId(command.requestId())
                .orElseThrow(() -> new IllegalStateException("재생할 행동 기록이 없습니다."));
        PlaySession session = playSessionRepository.findById(command.sessionId())
                .orElseThrow(() -> new ResourceNotFoundException("수사 기록을 찾을 수 없습니다."));
        if (!session.getUser().getId().equals(command.userId())) {
            throw new NotSessionOwnerException();
        }
        if (!isSameRequest(action, command)) {
            // 이유에 관계없이 같은 응답이며, 저장된 행의 내용은 담지 않는다 (D11)
            throw new InvalidRequestException("이미 사용된 requestId입니다.");
        }
        return reconstruct(action, session);
    }

    private static boolean isSameRequest(SessionAction action, ActionCommand command) {
        Long clueId = action.getClue() == null ? null : action.getClue().getId();
        Long caseSuspectId = action.getCaseSuspect() == null ? null : action.getCaseSuspect().getId();
        return action.getSession().getId().equals(command.sessionId())
                && action.getActionType() == command.actionType()
                && Objects.equals(clueId, command.clueId())
                && Objects.equals(caseSuspectId, command.caseSuspectId());
    }

    /**
     * 저장된 행으로 응답을 만드는 유일한 곳.
     * TODO(2-3): ActionReplayService 완성 시 이 메서드를 6.6의 정식 재구성으로 교체한다.
     * 지금은 임시 응답이다: message는 고정 문구이고 inferredClueIds는 항상 비어 있으며,
     * 배제·지목의 rebuttalText·bonusAwarded는 만들지 않는다. 교체할 때 조회가 더 필요하다.
     */
    private ActionResponse reconstruct(SessionAction action, PlaySession session) {
        boolean collected = action.getActionType() == ActionType.INVESTIGATE
                && action.getResult() == ActionResult.SUCCESS;
        return new ActionResponse(
                action.getResult(),
                action.getScoreDelta(),
                ActionMessages.ALREADY_PROCESSED,
                null,
                collected ? List.of(action.getClue().getId()) : null,
                collected ? List.of() : null,
                null,
                assembler.assemble(session));
    }
}
