package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.cases.entity.ValidationStatus;
import com.metamong.memorytrace.common.error.CaseUnavailableException;
import com.metamong.memorytrace.common.error.NotSessionOwnerException;
import com.metamong.memorytrace.common.error.ResourceNotFoundException;
import com.metamong.memorytrace.common.error.SessionEndedException;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import com.metamong.memorytrace.game.repository.PlaySessionRepository;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모든 게임 행동의 공통 단계 (docs/backend_design.md 6.2의 1~4-1). 대상 확인부터는 각 행동 서비스가 한다.
 * 행동 서비스의 READ_COMMITTED 트랜잭션 안에서, 다른 조회보다 먼저 불러야 한다.
 */
@Component
@RequiredArgsConstructor
public class ActionGuard {

    private final PlaySessionRepository playSessionRepository;
    private final SessionActionRepository sessionActionRepository;

    /**
     * @return 잠금을 얻은 세션. 같은 requestId를 이미 처리했으면 비어 있으며, 이때는 아무것도 쓰지 않아야 한다
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<PlaySession> enter(ActionCommand command) {
        if (sessionActionRepository.existsByRequestId(command.requestId())) {
            return Optional.empty();
        }
        // 이 트랜잭션에서 세션 행을 처음 읽는 조회여야 한다
        PlaySession session = playSessionRepository.findByIdForUpdate(command.sessionId())
                .orElseThrow(() -> new ResourceNotFoundException("수사 기록을 찾을 수 없습니다."));
        // 잠금을 기다리는 동안 앞 요청이 commit했을 수 있다 (D12)
        if (sessionActionRepository.existsByRequestId(command.requestId())) {
            return Optional.empty();
        }
        if (!session.getUser().getId().equals(command.userId())) {
            throw new NotSessionOwnerException();
        }
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw new SessionEndedException();
        }
        // 사건 행은 잠그지 않는다 (D29)
        if (session.getCaseFile().getValidationStatus() != ValidationStatus.VALID) {
            throw new CaseUnavailableException();
        }
        return Optional.of(session);
    }
}
