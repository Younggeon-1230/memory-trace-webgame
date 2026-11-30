package com.metamong.memorytrace.cases.repository;

import com.metamong.memorytrace.cases.entity.CluePrerequisite;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CluePrerequisiteRepository extends JpaRepository<CluePrerequisite, Long> {

    /** 이 사건의 단서에 걸린 선행 조건 전부. 단서와 선행 단서는 ID만 쓴다. */
    @Query("""
            select p from CluePrerequisite p
            where p.clue.caseFile.id = :caseId
            """)
    List<CluePrerequisite> findByCaseId(@Param("caseId") Long caseId);
}
