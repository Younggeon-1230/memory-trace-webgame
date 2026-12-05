package com.metamong.memorytrace.record.repository;

import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 마이페이지의 읽기 전용 조회. */
public interface MyRecordQueryRepository extends Repository<PlaySession, Long> {

    /** 한 ID(수사 또는 사건)의 현장 단서 수 */
    record ClueCount(Long id, long count) {
    }

    /** 내 수사를 최신순으로. caseId가 null이면 모든 사건 */
    @Query(value = """
            select s from PlaySession s
            join fetch s.caseFile
            where s.user.id = :userId and (:caseId is null or s.caseFile.id = :caseId)
            order by s.id desc
            """,
            countQuery = """
            select count(s) from PlaySession s
            where s.user.id = :userId and (:caseId is null or s.caseFile.id = :caseId)
            """)
    Page<PlaySession> findSessions(@Param("userId") Long userId, @Param("caseId") Long caseId, Pageable pageable);

    @Query("select s from PlaySession s where s.user.id = :userId")
    List<PlaySession> findAllSessions(@Param("userId") Long userId);

    @Query("""
            select new com.metamong.memorytrace.record.repository.MyRecordQueryRepository$ClueCount(
                c.session.id, count(c))
            from SessionClue c
            where c.session.id in :sessionIds
              and c.clue.kind = com.metamong.memorytrace.cases.entity.ClueKind.SCENE
            group by c.session.id
            """)
    List<ClueCount> countCollectedSceneClues(@Param("sessionIds") Collection<Long> sessionIds);

    @Query("""
            select new com.metamong.memorytrace.record.repository.MyRecordQueryRepository$ClueCount(
                c.caseFile.id, count(c))
            from Clue c
            where c.caseFile.id in :caseIds
              and c.kind = com.metamong.memorytrace.cases.entity.ClueKind.SCENE
            group by c.caseFile.id
            """)
    List<ClueCount> countSceneClues(@Param("caseIds") Collection<Long> caseIds);

    /** 한 수사의 행동을 처리한 순서로, 단서와 용의자 이름까지 */
    @Query("""
            select a from SessionAction a
            left join fetch a.clue
            left join fetch a.caseSuspect cs
            left join fetch cs.pokemon
            where a.session.id = :sessionId
            order by a.id
            """)
    List<SessionAction> findTimeline(@Param("sessionId") Long sessionId);
}
