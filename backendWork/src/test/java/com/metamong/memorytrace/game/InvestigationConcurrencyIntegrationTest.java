package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.repository.PlaySessionRepository;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 조사의 동시 요청 (docs/backend_design.md 6.8, 9.3의 T19 방식). */
class InvestigationConcurrencyIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    /** 멈춘 테스트를 끝내기 위한 제한 시간. 순서는 래치로 정한다. */
    private static final long TIMEOUT_SECONDS = 20;

    @MockitoSpyBean
    private PlaySessionRepository playSessionRepository;
    @MockitoSpyBean
    private SessionActionRepository sessionActionRepository;

    @RepeatedTest(5)
    @DisplayName("다른 requestId로 같은 조사 동시 2건: 반영 1건, 나머지는 REJECTED")
    void sameClueWithDifferentRequestIds() throws Exception {
        User player = newUser("race_clue");
        long sessionId = startSession(player, CASE3);

        List<Reply> replies = together(
                () -> investigate(player, sessionId, newRequestId(), E1),
                () -> investigate(player, sessionId, newRequestId(), E1));

        assertThat(replies).allSatisfy(reply -> assertThat(reply.status()).isEqualTo(200));
        assertThat(replies).extracting(reply -> reply.json().get("result").asText())
                .containsExactlyInAnyOrder("SUCCESS", "REJECTED");
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(jdbc.queryForList(
                "SELECT result FROM session_action WHERE session_id = ?", String.class, sessionId))
                .containsExactlyInAnyOrder("SUCCESS", "REJECTED");
    }

    /** 실제 동시 요청. 두 번째가 어느 조회에서 걸리는지는 보장하지 않는다. */
    @RepeatedTest(5)
    @DisplayName("같은 requestId 동시 2건: 반영 1건, 둘 다 200 SUCCESS")
    void sameRequestIdAtTheSameTime() throws Exception {
        User player = newUser("race_request");
        long sessionId = startSession(player, CASE3);
        String requestId = newRequestId();

        List<Reply> replies = together(
                () -> investigate(player, sessionId, requestId, E1),
                () -> investigate(player, sessionId, requestId, E1));

        assertThat(replies).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(200);
            assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
        });
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    /**
     * 요청이 잠금 조회에 들어간 것은 첫 requestId 조회가 끝났다는 뜻이다. 그 뒤에 상대를 commit하므로
     * 상대의 행은 잠금 직후 재조회에서만 발견할 수 있다. 재조회가 없거나 격리 수준이 READ_COMMITTED가
     * 아니면 같은 requestId의 insert까지 가서 200이 되지 않는다.
     */
    @Test
    @DisplayName("T19(조사): 잠금을 기다리는 사이 commit된 같은 requestId는 잠금 직후 재조회에서 재생한다")
    void requestCommittedWhileWaitingForTheLockIsFoundAfterTheLock() throws Exception {
        User player = newUser("t19");
        long sessionId = startSession(player, CASE3);
        String requestId = newRequestId();
        CountDownLatch enteringLock = new CountDownLatch(1);
        doAnswer(invocation -> {
            enteringLock.countDown();
            return passThrough(playSessionRepository, invocation);
        }).when(playSessionRepository).findByIdForUpdate(sessionId);

        Reply reply = whileOtherTransactionIsOpen(
                other -> {
                    lockSession(other, sessionId);
                    insertCollectedClue(other, sessionId, E1);
                    insertSuccessAction(other, sessionId, E1, requestId);
                },
                () -> investigate(player, sessionId, requestId, E1),
                enteringLock);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
        assertThat(reply.json().get("message").asText()).isEqualTo("이미 처리한 요청입니다.");
        verify(sessionActionRepository, never()).save(any(SessionAction.class));
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    /**
     * 2-3까지의 임시 동작: 서로 다른 세션의 같은 requestId는 잠금이 달라 둘 다 처리에 들어가고,
     * 늦은 쪽은 UNIQUE 충돌로 500이 된다. 2-3에서 이 기대값을 400 "이미 사용된 requestId입니다."로 바꾼다.
     * 지금 확인할 것은 늦은 요청의 변경이 하나도 남지 않는다는 것이다. 로그의 Duplicate entry는 예상한 것이다.
     */
    @Test
    @DisplayName("[2-3에서 400으로 변경] 다른 세션의 같은 requestId와 충돌하면 500이고 전부 롤백된다")
    void conflictWithAnotherSessionRollsEverythingBack() throws Exception {
        User player = newUser("conflict_late");
        long sessionId = startSession(player, CASE3);
        long otherSessionId = startSession(newUser("conflict_first"), CASE3);
        Map<String, Object> before = sessionRow(sessionId);
        String requestId = newRequestId();
        CountDownLatch savingAction = new CountDownLatch(1);
        doAnswer(invocation -> {
            // 이 시점에는 두 번의 requestId 조회를 지났고 session_clue를 이미 넣었다
            savingAction.countDown();
            return passThrough(sessionActionRepository, invocation);
        }).when(sessionActionRepository).save(any(SessionAction.class));

        Reply reply = whileOtherTransactionIsOpen(
                other -> insertSuccessAction(other, otherSessionId, E1, requestId),
                () -> investigate(player, sessionId, requestId, E2),
                savingAction);

        assertThat(reply.status()).isEqualTo(500);
        assertThat(reply.json().get("code").asText()).isEqualTo("INTERNAL_ERROR");
        verify(sessionActionRepository).save(any(SessionAction.class));
        assertThat(collectedCount(sessionId)).isZero();
        assertThat(actionCount(sessionId)).isZero();
        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(otherSessionId)).isEqualTo(1);
    }

    private interface SqlWork {
        void run(Connection connection) throws SQLException;
    }

    /**
     * 다른 연결에서 commit하지 않은 변경을 만든 상태로 요청을 보내고, 요청이 래치에 도달하면 commit한다.
     * 실패해도 상대 트랜잭션을 먼저 끝낸 뒤 요청 스레드의 종료를 기다린다. 잠금이 남으면 데이터 정리가 멈춘다.
     */
    private Reply whileOtherTransactionIsOpen(SqlWork otherWork, Callable<Reply> request, CountDownLatch reached)
            throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<Reply> response;
            try (Connection other = dataSource.getConnection()) {
                verifyTestDatabase(other);
                other.setAutoCommit(false);
                try {
                    otherWork.run(other);
                    response = executor.submit(request);
                    assertThat(reached.await(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                            .as("요청이 정해진 지점에 도달해야 한다").isTrue();
                    other.commit();
                } finally {
                    // commit한 뒤에는 아무것도 되돌리지 않는다
                    other.rollback();
                    other.setAutoCommit(true);
                }
            }
            return response.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            shutDown(executor);
        }
    }

    private List<Reply> together(Callable<Reply> first, Callable<Reply> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            List<Future<Reply>> replies = List.of(
                    executor.submit(() -> after(barrier, first)),
                    executor.submit(() -> after(barrier, second)));
            return List.of(replies.get(0).get(TIMEOUT_SECONDS, TimeUnit.SECONDS),
                    replies.get(1).get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        } finally {
            shutDown(executor);
        }
    }

    private static Reply after(CyclicBarrier barrier, Callable<Reply> request) throws Exception {
        barrier.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        return request.call();
    }

    /** 데이터를 지우기 전에 실행 중인 요청이 끝나기를 기다린다. */
    private static void shutDown(ExecutorService executor) throws InterruptedException {
        executor.shutdown();
        if (!executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }
    }

    /** spy로 감싼 리포지토리의 원래 동작. 인터페이스 프록시라 callRealMethod를 쓸 수 없다. */
    private static Object passThrough(Object spy, InvocationOnMock invocation) throws Throwable {
        return mockingDetails(spy).getMockCreationSettings().getDefaultAnswer().answer(invocation);
    }

    private static void lockSession(Connection connection, long sessionId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT session_id FROM play_session WHERE session_id = ? FOR UPDATE")) {
            statement.setLong(1, sessionId);
            statement.executeQuery().close();
        }
    }

    private static void insertCollectedClue(Connection connection, long sessionId, long clueId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO session_clue (session_id, clue_id, collected_at) VALUES (?, ?, '2026-12-05 12:00:00')")) {
            statement.setLong(1, sessionId);
            statement.setLong(2, clueId);
            statement.executeUpdate();
        }
    }

    private static void insertSuccessAction(Connection connection, long sessionId, long clueId, String requestId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO session_action
                    (session_id, action_type, clue_id, result, score_delta, dedup_key, request_id, created_at)
                VALUES (?, 'INVESTIGATE', ?, 'SUCCESS', 0, ?, ?, '2026-12-05 12:00:00')
                """)) {
            statement.setLong(1, sessionId);
            statement.setLong(2, clueId);
            statement.setString(3, "INV:" + clueId);
            statement.setString(4, requestId);
            statement.executeUpdate();
        }
    }
}
