package com.metamong.memorytrace.auth.service;

import com.metamong.memorytrace.auth.repository.UserRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 튜토리얼 처리 여부만 계정에 남긴다. 연습 사건의 진행과 판정은 브라우저에서 하며 게임 기록을 만들지 않는다
 * (docs/tutorial_design.md 2, 8).
 */
@Service
@RequiredArgsConstructor
public class TutorialService {

    private final UserRepository userRepository;
    private final Clock clock;

    /** 완료와 건너뛰기. 이미 기록이 있으면 아무것도 바꾸지 않는다. */
    @Transactional
    public void complete(Long userId) {
        userRepository.markTutorialCompleted(userId, LocalDateTime.now(clock));
    }
}
