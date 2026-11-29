package com.metamong.memorytrace.game.repository;

import com.metamong.memorytrace.game.entity.SessionAction;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionActionRepository extends JpaRepository<SessionAction, Long> {

    /** 엔티티를 읽지 않는 존재 확인. 잠금 전에 세션 행이나 연관이 로딩되지 않는다. */
    boolean existsByRequestId(String requestId);

    Optional<SessionAction> findByRequestId(String requestId);

    boolean existsBySessionIdAndDedupKey(Long sessionId, String dedupKey);
}
