package com.metamong.memorytrace.game.repository;

import com.metamong.memorytrace.game.entity.SessionAction;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SessionActionRepository extends JpaRepository<SessionAction, Long> {

    /** 엔티티를 읽지 않는 존재 확인. 잠금 전에 세션 행이나 연관이 로딩되지 않는다. */
    boolean existsByRequestId(String requestId);

    Optional<SessionAction> findByRequestId(String requestId);

    boolean existsBySessionIdAndDedupKey(Long sessionId, String dedupKey);

    /** 한 세션에서 기준 행 뒤에 남은 행동. 처리한 순서(action_id)로 */
    List<SessionAction> findBySessionIdAndIdGreaterThanOrderByIdAsc(Long sessionId, Long actionId);

    /** 한 세션에서 기준 행보다 먼저 처리한 행동 */
    List<SessionAction> findBySessionIdAndIdLessThanOrderByIdAsc(Long sessionId, Long actionId);
}
