package com.metamong.memorytrace.auth.service;

import com.metamong.memorytrace.common.error.LoginLockedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 같은 아이디로 5번 연속 실패하면 5분 동안 로그인을 막는다 (docs/api_spec.md 1장).
 * 횟수는 메모리에만 두므로 서버를 다시 시작하면 사라진다. 없는 아이디도 똑같이 센다.
 */
@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {

    private static final int MAX_FAILURES = 5;
    private static final Duration LOCK_TIME = Duration.ofMinutes(5);
    /** 아무 아이디나 보내 메모리를 늘릴 수 있어, 이만큼 쌓이면 지난 항목을 지운다. */
    private static final int CLEANUP_SIZE = 10_000;

    private final Clock clock;
    private final ConcurrentHashMap<String, Attempts> attemptsByLoginId = new ConcurrentHashMap<>();

    /**
     * 비밀번호를 확인하기 전에 부른다. 시도를 먼저 세므로 동시에 여러 번 보내도 5번까지만 확인한다.
     * 성공하면 {@link #reset}으로 지워야 한다.
     *
     * @throws LoginLockedException 잠겨 있을 때. 이때의 시도는 세지 않아 잠금이 늘어나지 않는다
     */
    public void acquire(String loginId) {
        Instant now = clock.instant();
        if (attemptsByLoginId.size() >= CLEANUP_SIZE) {
            attemptsByLoginId.values().removeIf(attempts -> attempts.isExpired(now));
        }
        AtomicBoolean locked = new AtomicBoolean();
        attemptsByLoginId.compute(loginId, (id, attempts) -> {
            if (attempts == null || attempts.isExpired(now)) {
                return new Attempts(1, now);
            }
            if (attempts.count() >= MAX_FAILURES) {
                locked.set(true);
                return attempts;
            }
            return new Attempts(attempts.count() + 1, now);
        });
        if (locked.get()) {
            throw new LoginLockedException();
        }
    }

    public void reset(String loginId) {
        attemptsByLoginId.remove(loginId);
    }

    /** 마지막으로 센 시도에서 5분이 지나면 처음부터 다시 센다. */
    private record Attempts(int count, Instant lastAt) {

        boolean isExpired(Instant now) {
            return !now.isBefore(lastAt.plus(LOCK_TIME));
        }
    }
}
