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
import java.util.Optional;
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

    /** 행동 서비스가 "이미 처리됨"을 알린 요청의 재생. 기록이 반드시 있어야 한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public ActionResponse replay(ActionCommand command) {
        return findAndReplay(command)
                .orElseThrow(() -> new IllegalStateException("재생할 행동 기록이 없습니다."));
    }

    /**
     * insert가 충돌한 뒤의 재조회 (6.8의 흐름 3).
     *
     * @return 같은 requestId의 기록이 없으면 비어 있다. 있으면 {@link #replay}와 같은 검사를 거친다
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<ActionResponse> replayIfRecorded(ActionCommand command) {
        return findAndReplay(command);
    }

    private Optional<ActionResponse> findAndReplay(ActionCommand command) {
        return sessionActionRepository.findByRequestId(command.requestId())
                .map(action -> verifyAndReconstruct(action, command));
    }

    /**
     * 검사 순서는 고정이다: 경로의 세션 존재(404) → 소유자(403) → 저장된 행이 이번 요청과 같음(400).
     * 진행 중 여부와 사건의 검증 상태는 보지 않는다.
     */
    private ActionResponse verifyAndReconstruct(SessionAction action, ActionCommand command) {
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

    /** 저장된 행과 그 뒤의 이력으로 응답을 만드는 유일한 곳. state만 지금의 상태다. */
    private ActionResponse reconstruct(SessionAction action, PlaySession session) {
        if (action.getActionType() == ActionType.EXCLUDE) {
            return reconstructExclusion(action, session);
        }
        if (action.getActionType() == ActionType.ACCUSE) {
            return reconstructAccusation(action, session);
        }
        if (action.getResult() == ActionResult.REJECTED) {
            return new ActionResponse(action.getResult(), action.getScoreDelta(),
                    ActionMessages.ALREADY_INVESTIGATED, null, null, null, null, assembler.assemble(session));
        }
        List<Long> inferredClueIds = inferredBy(action, session.getId());
        return new ActionResponse(action.getResult(), action.getScoreDelta(),
                ActionMessages.investigated(inferredClueIds), null,
                List.of(action.getClue().getId()), inferredClueIds, null, assembler.assemble(session));
    }

    private ActionResponse reconstructAccusation(SessionAction action, PlaySession session) {
        if (action.getResult() == ActionResult.REJECTED) {
            return ActionResponse.rejected(ActionMessages.ACCUSE_NOT_ACTIVE, assembler.assemble(session));
        }
        String message = ActionMessages.accused(action.getResult(),
                action.getCaseSuspect().getPokemon().getNameKo(), action.getDedupKey());
        // 보너스 여부는 수사를 끝낸 뒤에는 바뀌지 않는다
        Boolean bonus = action.getResult() == ActionResult.SUCCESS ? session.isBonusAwarded() : null;
        return ActionResponse.accused(action.getResult(), action.getScoreDelta(), message, bonus,
                assembler.assemble(session));
    }

    private ActionResponse reconstructExclusion(SessionAction action, PlaySession session) {
        String message = action.getResult() == ActionResult.REJECTED
                ? rejectionReason(action, session.getId())
                : ActionMessages.excluded(action.getResult(), action.getCaseSuspect().getPokemon().getNameKo());
        String rebuttalText = action.getResult() == ActionResult.FAIL ? action.getClue().getRebuttalText() : null;
        return ActionResponse.excluded(action.getResult(), action.getScoreDelta(), message, rebuttalText,
                assembler.assemble(session));
    }

    /** 거절 사유는 저장하지 않으므로 그 행보다 먼저 처리한 이력으로 다시 판단한다. 순서는 처음 처리와 같다 (6.6). */
    private String rejectionReason(SessionAction rejected, Long sessionId) {
        List<SessionAction> earlier =
                sessionActionRepository.findBySessionIdAndIdLessThanOrderByIdAsc(sessionId, rejected.getId());
        Long clueId = rejected.getClue().getId();
        Long suspectId = rejected.getCaseSuspect().getId();
        boolean collected = earlier.stream().anyMatch(row -> row.getResult() == ActionResult.SUCCESS
                && (row.getActionType() == ActionType.INVESTIGATE || row.getActionType() == ActionType.INFER)
                && row.getClue().getId().equals(clueId));
        if (!collected) {
            return ActionMessages.CLUE_NOT_COLLECTED;
        }
        boolean removed = earlier.stream().anyMatch(row -> row.getCaseSuspect() != null
                && row.getCaseSuspect().getId().equals(suspectId)
                && (row.getActionType() == ActionType.EXCLUDE && row.getResult() == ActionResult.SUCCESS
                || row.getActionType() == ActionType.ACCUSE && row.getResult() == ActionResult.FAIL));
        return removed ? ActionMessages.SUSPECT_NOT_ACTIVE : ActionMessages.ALREADY_SUBMITTED;
    }

    /**
     * 이 조사가 만든 추론 단서: 같은 세션에서 이 행 바로 뒤에 이어지는 INFER 행들 (6.6).
     * action_id는 전체 세션이 함께 쓰므로 세션으로 제한하지 않으면 연속하지 않는다.
     */
    private List<Long> inferredBy(SessionAction investigation, Long sessionId) {
        return sessionActionRepository
                .findBySessionIdAndIdGreaterThanOrderByIdAsc(sessionId, investigation.getId()).stream()
                .takeWhile(next -> next.getActionType() == ActionType.INFER)
                .map(next -> next.getClue().getId())
                .toList();
    }
}
