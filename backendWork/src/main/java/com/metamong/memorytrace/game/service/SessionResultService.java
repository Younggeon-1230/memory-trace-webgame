package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.common.error.NotSessionOwnerException;
import com.metamong.memorytrace.common.error.ResourceNotFoundException;
import com.metamong.memorytrace.common.error.SessionInProgressException;
import com.metamong.memorytrace.game.dto.SessionResultResponse;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.entity.SessionSuspect;
import com.metamong.memorytrace.game.repository.PlaySessionRepository;
import com.metamong.memorytrace.game.repository.SessionSuspectRepository;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 끝난 수사의 결과 조회. 사건의 공개·검증 상태와 관계없이 볼 수 있다 (7.5). */
@Service
@RequiredArgsConstructor
public class SessionResultService {

    private final PlaySessionRepository playSessionRepository;
    private final SessionSuspectRepository sessionSuspectRepository;

    /** 존재(404) → 소유자(403) → 종료 여부(409) 순서. 진행 중에는 정답을 내보내지 않는다. */
    @Transactional(readOnly = true)
    public SessionResultResponse getResult(Long userId, Long sessionId) {
        PlaySession session = playSessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("수사 기록을 찾을 수 없습니다."));
        if (!session.getUser().getId().equals(userId)) {
            throw new NotSessionOwnerException();
        }
        if (session.getStatus() == SessionStatus.IN_PROGRESS) {
            throw new SessionInProgressException();
        }
        CaseFile caseFile = session.getCaseFile();
        Pokemon answer = caseFile.getAnswerPokemon();
        return new SessionResultResponse(
                session.getId(), caseFile.getId(), caseFile.getCaseCode(), caseFile.getTitle(),
                session.getStatus(), session.getScore(), session.getGrade(), session.isBonusAwarded(),
                session.getWrongExclusionCount(), session.getAccusationCount(),
                new SessionResultResponse.Answer(answer.getId(), answer.getNameKo(), answer.getSpritePath()),
                caseFile.getTruthText(), caseFile.getMotiveText(), caseFile.getTwistText(),
                sessionSuspectRepository.findBySessionIdWithDetail(sessionId).stream()
                        .filter(suspect -> !suspect.getCaseSuspect().getPokemon().getId().equals(answer.getId()))
                        .map(SessionResultService::summary)
                        .toList(),
                session.getStartedAt(), session.getEndedAt());
    }

    private static SessionResultResponse.ExclusionSummaryDto summary(SessionSuspect suspect) {
        return new SessionResultResponse.ExclusionSummaryDto(
                suspect.getCaseSuspect().getId(),
                suspect.getCaseSuspect().getPokemon().getNameKo(),
                suspect.getStatus(),
                suspect.getBasisClue() == null ? null : suspect.getBasisClue().getName());
    }
}
