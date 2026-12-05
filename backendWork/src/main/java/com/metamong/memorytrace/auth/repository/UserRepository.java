package com.metamong.memorytrace.auth.repository;

import com.metamong.memorytrace.auth.entity.User;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByLoginId(String loginId);

    boolean existsByLoginId(String loginId);

    /** 아직 기록이 없을 때만 채운다. 동시에 호출해도 최초 시각이 남는다. */
    @Modifying(clearAutomatically = true)
    @Query("update User u set u.tutorialCompletedAt = :now where u.id = :userId and u.tutorialCompletedAt is null")
    int markTutorialCompleted(@Param("userId") Long userId, @Param("now") LocalDateTime now);
}
