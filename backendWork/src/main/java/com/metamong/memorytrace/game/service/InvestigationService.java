package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.common.error.TargetNotInCaseException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.entity.SessionClue;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.repository.SessionClueRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 현장 조사 (docs/backend_design.md 6.3). 추론 단서는 같은 트랜잭션 안에서 {@link InferenceService}가 만든다. */
@Service
@RequiredArgsConstructor
public class InvestigationService {

    private final ActionGuard actionGuard;
    private final ClueRepository clueRepository;
    private final SessionClueRepository sessionClueRepository;
    private final SessionActionRepository sessionActionRepository;
    private final InferenceService inferenceService;
    private final GameStateAssembler assembler;
    private final Clock clock;

    /**
     * 격리 수준이 READ_COMMITTED가 아니면 잠금을 기다리는 동안 commit된 행이 보이지 않는다 (6.1).
     * UNIQUE 충돌은 여기에서 잡지 않는다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ActionOutcome investigate(ActionCommand command) {
        Optional<PlaySession> entered = actionGuard.enter(command);
        if (entered.isEmpty()) {
            return new ActionOutcome.AlreadyProcessed();
        }
        PlaySession session = entered.get();
        Clue clue = sceneClueOfCase(command.clueId(), session.getCaseFile().getId());

        String dedupKey = "INV:" + clue.getId();
        LocalDateTime now = LocalDateTime.now(clock);
        if (sessionClueRepository.existsBySessionIdAndClueId(session.getId(), clue.getId())
                || sessionActionRepository.existsBySessionIdAndDedupKey(session.getId(), dedupKey)) {
            sessionActionRepository.save(SessionAction.rejected(
                    session, ActionType.INVESTIGATE, clue, null, command.requestId(), now));
            return new ActionOutcome.Completed(ActionResponse.rejected(
                    ActionMessages.ALREADY_INVESTIGATED, assembler.assemble(session)));
        }

        sessionClueRepository.save(SessionClue.collected(session, clue, now));
        sessionActionRepository.save(SessionAction.accepted(session, ActionType.INVESTIGATE, clue, null,
                ActionResult.SUCCESS, 0, dedupKey, command.requestId(), now));
        // INVESTIGATE 행 뒤에 INFER 행이 이어져야 재생(2-3)에서 이 조사의 추론을 찾을 수 있다 (6.6)
        List<Long> inferredClueIds = inferenceService.collect(session, now);
        String message = inferredClueIds.isEmpty() ? ActionMessages.INVESTIGATED : ActionMessages.INFERRED;
        return new ActionOutcome.Completed(ActionResponse.investigated(
                message, clue.getId(), inferredClueIds, assembler.assemble(session)));
    }

    /** 사건 소속을 먼저 본다. 없는 단서와 다른 사건의 단서는 종류와 관계없이 같은 응답이 된다. */
    private Clue sceneClueOfCase(Long clueId, Long caseId) {
        Clue clue = clueRepository.findById(clueId)
                .filter(found -> found.getCaseFile().getId().equals(caseId))
                .orElseThrow(() -> new TargetNotInCaseException("이 사건의 단서가 아닙니다."));
        if (clue.getKind() != ClueKind.SCENE) {
            throw new TargetNotInCaseException("현장에서 조사할 수 있는 곳이 아닙니다.");
        }
        return clue;
    }
}
