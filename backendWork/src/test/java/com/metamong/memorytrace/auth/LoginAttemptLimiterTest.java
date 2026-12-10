package com.metamong.memorytrace.auth;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.auth.service.LoginAttemptLimiter;
import com.metamong.memorytrace.common.error.LoginLockedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 로그인 실패 잠금. 시계를 직접 움직여 DB 없이 확인한다. */
class LoginAttemptLimiterTest {

    private final MovableClock clock = new MovableClock();
    private final LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);

    @Test
    @DisplayName("5번까지는 확인하고 6번째부터 막는다")
    void locksAfterFiveFailures() {
        attempt("tester", 5);

        assertLocked("tester");
    }

    @Test
    @DisplayName("잠금은 5번째 시도에서 5분 뒤에 풀리고, 잠긴 동안의 시도로 늘어나지 않는다")
    void unlocksAfterFiveMinutes() {
        attempt("tester", 5);

        clock.advance(Duration.ofMinutes(5).minusSeconds(1));
        assertLocked("tester");
        clock.advance(Duration.ofSeconds(1));

        attempt("tester", 5);
        assertLocked("tester");
    }

    @Test
    @DisplayName("성공하면 횟수를 처음부터 다시 센다")
    void successResetsTheCount() {
        attempt("tester", 4);
        limiter.acquire("tester");
        limiter.reset("tester");

        attempt("tester", 5);
        assertLocked("tester");
    }

    @Test
    @DisplayName("마지막 시도에서 5분이 지나면 이전 실패를 잊는다")
    void oldFailuresExpire() {
        attempt("tester", 4);
        clock.advance(Duration.ofMinutes(5));

        attempt("tester", 5);
        assertLocked("tester");
    }

    @Test
    @DisplayName("다른 아이디는 영향받지 않는다")
    void countsEachLoginIdSeparately() {
        attempt("tester", 5);

        assertThatCode(() -> limiter.acquire("another")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("동시에 50번 시도해도 5번만 통과한다")
    void concurrentAttemptsPassOnlyFiveTimes() throws Exception {
        Callable<Boolean> call = () -> {
            try {
                limiter.acquire("tester");
                return true;
            } catch (LoginLockedException e) {
                return false;
            }
        };
        List<Boolean> passed = new ArrayList<>();
        ExecutorService executor = Executors.newFixedThreadPool(10);
        try {
            for (Future<Boolean> result : executor.invokeAll(java.util.Collections.nCopies(50, call))) {
                passed.add(result.get());
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(passed).filteredOn(Boolean::booleanValue).hasSize(5);
    }

    private void attempt(String loginId, int times) {
        for (int i = 0; i < times; i++) {
            assertThatCode(() -> limiter.acquire(loginId)).doesNotThrowAnyException();
        }
    }

    private void assertLocked(String loginId) {
        assertThatThrownBy(() -> limiter.acquire(loginId)).isInstanceOf(LoginLockedException.class);
    }

    private static final class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-12-10T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
