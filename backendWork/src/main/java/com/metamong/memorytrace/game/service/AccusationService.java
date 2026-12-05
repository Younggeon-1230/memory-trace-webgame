package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.common.error.TargetNotInCaseException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.entity.SessionSuspect;
import com.metamong.memorytrace.game.entity.SuspectStatus;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.repository.SessionSuspectRepository;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 최종 지목 (docs/backend_design.md 6.5). 정답은 서버 안에서만 비교한다. */
@Service
@RequiredArgsConstructor
public class AccusationService {

    private final ActionGuard actionGuard;
    private final SessionSuspectRepository sessionSuspectRepository;
    private final SessionActionRepository sessionActionRepository;
    private final GameStateAssembler assembler;
    private final Clock clock;

    /** 격리 수준과 예외 처리는 조사와 같다 (6.1, 6.8). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ActionOutcome accuse(ActionCommand command) {
        Optional<PlaySession> entered = actionGuard.enter(command);
        if (entered.isEmpty()) {
            return new ActionOutcome.AlreadyProcessed();
        }
        PlaySession session = entered.get();
        List<SessionSuspect> suspects = sessionSuspectRepository.findBySessionIdWithDetail(session.getId());
        SessionSuspect accused = suspects.stream()
                .filter(suspect -> suspect.getCaseSuspect().getId().equals(command.caseSuspectId()))
                .findFirst()
                .orElseThrow(() -> new TargetNotInCaseException("이 사건의 용의자가 아닙니다."));

        LocalDateTime now = LocalDateTime.now(clock);
        String dedupKey = "ACC:" + (session.getAccusationCount() + 1);
        if (accused.getStatus() != SuspectStatus.ACTIVE
                || sessionActionRepository.existsBySessionIdAndDedupKey(session.getId(), dedupKey)) {
            sessionActionRepository.save(SessionAction.rejected(
                    session, ActionType.ACCUSE, null, accused.getCaseSuspect(), command.requestId(), now));
            return new ActionOutcome.Completed(
                    ActionResponse.rejected(ActionMessages.ACCUSE_NOT_ACTIVE, assembler.assemble(session)));
        }

        Pokemon pokemon = accused.getCaseSuspect().getPokemon();
        boolean correct = pokemon.getId().equals(session.getCaseFile().getAnswerPokemon().getId());
        session.countAccusation();
        ActionResult result;
        int delta;
        Boolean bonus = null;
        if (correct) {
            result = ActionResult.SUCCESS;
            bonus = ScorePolicy.isBonusEligible(suspects.stream()
                    .filter(suspect -> suspect != accused)
                    .map(SessionSuspect::getStatus)
                    .toList());
            delta = ScorePolicy.bonusDelta(bonus);
            solve(session, delta, bonus, now);
        } else {
            result = ActionResult.FAIL;
            delta = ScorePolicy.wrongAccusationDelta(session.getScore());
            session.changeScore(delta);
            accused.eliminateByWrongAccusation(now);
            if (session.getAccusationCount() >= ScorePolicy.MAX_ACCUSATIONS) {
                // 실패의 0점 처리는 행동의 score_delta에 넣지 않는다 (D16)
                session.finish(SessionStatus.FAILED,
                        ScorePolicy.finalScore(SessionStatus.FAILED, session.getScore()), null, now);
            }
        }
        sessionActionRepository.save(SessionAction.accepted(session, ActionType.ACCUSE, null,
                accused.getCaseSuspect(), result, delta, dedupKey, command.requestId(), now));
        String message = ActionMessages.accused(result, pokemon.getNameKo(), dedupKey);
        return new ActionOutcome.Completed(
                ActionResponse.accused(result, delta, message, bonus, assembler.assemble(session)));
    }

    private static void solve(PlaySession session, int bonusDelta, boolean bonus, LocalDateTime now) {
        session.changeScore(bonusDelta);
        if (bonus) {
            session.awardBonus();
        }
        int score = ScorePolicy.finalScore(SessionStatus.SOLVED, session.getScore());
        session.finish(SessionStatus.SOLVED, score, ScorePolicy.grade(SessionStatus.SOLVED, score,
                session.getWrongExclusionCount(), session.getAccusationCount(), bonus), now);
    }
}
