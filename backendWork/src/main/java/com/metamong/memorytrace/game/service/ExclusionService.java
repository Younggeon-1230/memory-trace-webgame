package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.EvidenceRule;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.common.error.TargetNotInCaseException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.entity.SessionSuspect;
import com.metamong.memorytrace.game.entity.SuspectStatus;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.repository.SessionClueRepository;
import com.metamong.memorytrace.game.repository.SessionSuspectRepository;
import com.metamong.memorytrace.judge.JudgeRegistry;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import com.metamong.memorytrace.pokemon.repository.PokemonTraitRepository;
import com.metamong.memorytrace.pokemon.service.PokemonProfileMapper;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 증거로 용의자 배제 (docs/backend_design.md 6.4). 판정은 검증기와 같은 판정기를 쓴다. */
@Service
@RequiredArgsConstructor
public class ExclusionService {

    private final ActionGuard actionGuard;
    private final ClueRepository clueRepository;
    private final SessionClueRepository sessionClueRepository;
    private final SessionSuspectRepository sessionSuspectRepository;
    private final SessionActionRepository sessionActionRepository;
    private final PokemonTraitRepository pokemonTraitRepository;
    private final JudgeRegistry judges;
    private final GameStateAssembler assembler;
    private final Clock clock;

    /** 격리 수준과 예외 처리는 조사와 같다 (6.1, 6.8). */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ActionOutcome exclude(ActionCommand command) {
        Optional<PlaySession> entered = actionGuard.enter(command);
        if (entered.isEmpty()) {
            return new ActionOutcome.AlreadyProcessed();
        }
        PlaySession session = entered.get();
        Clue clue = clueRepository.findById(command.clueId())
                .filter(found -> found.getCaseFile().getId().equals(session.getCaseFile().getId()))
                .orElseThrow(() -> new TargetNotInCaseException("이 사건의 단서가 아닙니다."));
        // 세션의 용의자 행은 그 사건의 용의자로만 만들어진다
        SessionSuspect suspect = sessionSuspectRepository
                .findBySessionIdAndCaseSuspectId(session.getId(), command.caseSuspectId())
                .orElseThrow(() -> new TargetNotInCaseException("이 사건의 용의자가 아닙니다."));

        LocalDateTime now = LocalDateTime.now(clock);
        String dedupKey = "EXC:" + clue.getId() + ":" + command.caseSuspectId();
        if (!sessionClueRepository.existsBySessionIdAndClueId(session.getId(), clue.getId())) {
            return reject(command, session, clue, suspect, ActionMessages.CLUE_NOT_COLLECTED, now);
        }
        if (suspect.getStatus() != SuspectStatus.ACTIVE) {
            return reject(command, session, clue, suspect, ActionMessages.SUSPECT_NOT_ACTIVE, now);
        }
        if (sessionActionRepository.existsBySessionIdAndDedupKey(session.getId(), dedupKey)) {
            return reject(command, session, clue, suspect, ActionMessages.ALREADY_SUBMITTED, now);
        }

        Pokemon pokemon = suspect.getCaseSuspect().getPokemon();
        boolean excluded = excludes(clue.getRule(), pokemon);
        ActionResult result = excluded ? ActionResult.SUCCESS : ActionResult.FAIL;
        int delta = excluded ? 0 : ScorePolicy.wrongExclusionDelta(session.getScore());
        if (excluded) {
            suspect.excludeByEvidence(clue, now);
        } else {
            session.applyWrongExclusion(delta);
        }
        sessionActionRepository.save(SessionAction.accepted(session, ActionType.EXCLUDE, clue,
                suspect.getCaseSuspect(), result, delta, dedupKey, command.requestId(), now));
        return new ActionOutcome.Completed(ActionResponse.excluded(result, delta,
                ActionMessages.excluded(result, pokemon.getNameKo()),
                excluded ? null : clue.getRebuttalText(), assembler.assemble(session)));
    }

    /** 규칙이 없는 단서로는 아무도 배제할 수 없다. */
    private boolean excludes(EvidenceRule rule, Pokemon pokemon) {
        return rule != null && judges.excludes(rule.getConditionType(), rule.getConditionValue(),
                PokemonProfileMapper.toProfile(pokemon, pokemonTraitRepository.findByPokemonId(pokemon.getId())));
    }

    private ActionOutcome reject(ActionCommand command, PlaySession session, Clue clue, SessionSuspect suspect,
                                 String message, LocalDateTime now) {
        sessionActionRepository.save(SessionAction.rejected(
                session, ActionType.EXCLUDE, clue, suspect.getCaseSuspect(), command.requestId(), now));
        return new ActionOutcome.Completed(ActionResponse.rejected(message, assembler.assemble(session)));
    }
}
