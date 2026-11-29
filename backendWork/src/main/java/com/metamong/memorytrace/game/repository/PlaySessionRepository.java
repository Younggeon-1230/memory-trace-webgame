package com.metamong.memorytrace.game.repository;

import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaySessionRepository extends JpaRepository<PlaySession, Long> {

    /**
     * 행동 처리용 잠금 조회 (SELECT … FOR UPDATE). 같은 세션의 행동은 한 줄로 처리된다.
     * 다른 테이블의 행까지 잠기지 않도록 fetch join을 붙이지 않는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from PlaySession s where s.id = :sessionId")
    Optional<PlaySession> findByIdForUpdate(@Param("sessionId") Long sessionId);

    /** 한 회원의 모든 세션을 쿼리 한 번으로 읽는다. */
    @Query("""
            select new com.metamong.memorytrace.game.repository.SessionRecordRow(
                s.id, s.caseFile.id, s.status, s.score, s.grade)
            from PlaySession s
            where s.user.id = :userId
            order by s.id
            """)
    List<SessionRecordRow> findRecordRowsByUserId(@Param("userId") Long userId);

    /** 회원의 사건별 진행 중 세션. UNIQUE(user_id, case_id, active_flag)로 최대 1개다. */
    Optional<PlaySession> findByUserIdAndCaseFileIdAndStatus(Long userId, Long caseId, SessionStatus status);
}
