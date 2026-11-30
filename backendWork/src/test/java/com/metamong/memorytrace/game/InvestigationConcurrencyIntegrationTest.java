package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 조사의 동시 요청 (docs/backend_design.md 6.8, 9.3의 T19 방식). */
class InvestigationConcurrencyIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    private static final long E4 = 23L;
    /** CASE 3의 추론 단서. 선행 단서는 E2, E4다. */
    private static final long I1 = 25L;
    private static final String REUSED_BODY = """
            {"code":"VALIDATION_ERROR","message":"이미 사용된 requestId입니다."}""";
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
        // 한쪽은 처리, 한쪽은 재생이지만 응답이 같다
        assertThat(replies.get(1).json()).isEqualTo(replies.get(0).json());
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    @RepeatedTest(5)
    @DisplayName("T5(조사): 추론이 생기는 같은 requestId 동시 2건: 두 응답이 같고 추론은 1번")
    void sameInferringRequestAtTheSameTime() throws Exception {
        User player = newUser("race_replay_infer");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);
        String requestId = newRequestId();

        List<Reply> replies = together(
                () -> investigate(player, sessionId, requestId, E4),
                () -> investigate(player, sessionId, requestId, E4));

        assertThat(replies).allSatisfy(reply -> assertThat(inferredIds(reply)).containsExactly(I1));
        assertThat(replies.get(1).json()).isEqualTo(replies.get(0).json());
        assertThat(actionCount(sessionId)).isEqualTo(3);
        assertInferredOnce(sessionId);
    }

    /** 어느 지점에서 걸리는지(사전 조회 또는 insert 충돌)는 보장하지 않는다. 결과는 같아야 한다. */
    @RepeatedTest(5)
    @DisplayName("T20: 다른 세션에 같은 requestId 동시 전송: 하나는 성공, 하나는 400")
    void sameRequestIdForTwoSessionsAtTheSameTime() throws Exception {
        User first = newUser("race_cross_a");
        User second = newUser("race_cross_b");
        long firstSession = startSession(first, CASE3);
        long secondSession = startSession(second, CASE3);
        String requestId = newRequestId();

        List<Reply> replies = together(
                () -> investigate(first, firstSession, requestId, E1),
                () -> investigate(second, secondSession, requestId, E2));

        assertThat(replies).extracting(Reply::status).containsExactlyInAnyOrder(200, 400);
        assertThat(replies).filteredOn(reply -> reply.status() == 400)
                .singleElement().extracting(Reply::body).isEqualTo(REUSED_BODY);
        assertThat(actionCount(firstSession) + actionCount(secondSession)).isEqualTo(1);
        assertThat(collectedCount(firstSession) + collectedCount(secondSession)).isEqualTo(1);
    }

    @RepeatedTest(5)
    @DisplayName("추론의 선행 단서 2개를 동시에 조사: I1은 정확히 1번 생성된다")
    void prerequisitesAtTheSameTimeInferOnce() throws Exception {
        User player = newUser("race_infer");
        long sessionId = startSession(player, CASE3);

        List<Reply> replies = together(
                () -> investigate(player, sessionId, newRequestId(), E2),
                () -> investigate(player, sessionId, newRequestId(), E4));

        assertThat(replies).allSatisfy(reply -> assertThat(reply.status()).isEqualTo(200));
        // 어느 쪽이 나중인지는 정해지지 않지만, 나중에 처리한 한쪽 응답에만 I1이 있다
        assertThat(replies.stream().flatMap(reply -> inferredIds(reply).stream())).containsExactly(I1);
        assertInferredOnce(sessionId);
    }

    /**
     * 첫 요청(E2)이 세션 잠금을 쥔 채 commit 전에 멈추고, 두 번째(E4)가 잠금 조회에 들어간 뒤에 풀어 준다.
     * 두 번째가 잠금을 기다리지 않으면 commit되지 않은 E2를 보지 못해 I1이 생기지 않는다.
     */
    @Test
    @DisplayName("추론의 선행 단서(순서 고정): 먼저 잠금을 얻은 E2 뒤에 처리한 E4가 I1을 만든다")
    void waitingPrerequisiteSeesTheCommittedOne() throws Exception {
        User player = newUser("race_infer_order");
        long sessionId = startSession(player, CASE3);
        CountDownLatch firstHoldsLock = new CountDownLatch(1);
        CountDownLatch secondEnteringLock = new CountDownLatch(1);
        AtomicInteger lockCalls = new AtomicInteger();
        doAnswer(invocation -> {
            if (lockCalls.incrementAndGet() == 2) {
                secondEnteringLock.countDown();
            }
            return passThrough(playSessionRepository, invocation);
        }).when(playSessionRepository).findByIdForUpdate(sessionId);
        AtomicInteger saves = new AtomicInteger();
        doAnswer(invocation -> {
            Object saved = passThrough(sessionActionRepository, invocation);
            if (saves.incrementAndGet() == 1) {
                firstHoldsLock.countDown();
                assertThat(secondEnteringLock.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            }
            return saved;
        }).when(sessionActionRepository).save(any(SessionAction.class));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<Reply> first = executor.submit(() -> investigate(player, sessionId, newRequestId(), E2));
            assertThat(firstHoldsLock.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            Future<Reply> second = executor.submit(() -> investigate(player, sessionId, newRequestId(), E4));

            assertThat(inferredIds(first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))).isEmpty();
            assertThat(inferredIds(second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))).containsExactly(I1);
        } finally {
            shutDown(executor);
        }
        assertInferredOnce(sessionId);
    }

    private void assertInferredOnce(long sessionId) {
        assertThat(jdbc.queryForList(
                "SELECT clue_id FROM session_clue WHERE session_id = ? ORDER BY clue_id", Long.class, sessionId))
                .containsExactly(E2, E4, I1);
        assertThat(jdbc.queryForList("""
                SELECT dedup_key FROM session_action WHERE session_id = ? AND action_type = 'INFER'
                """, String.class, sessionId))
                .containsExactly("INF:25");
    }

    private static List<Long> inferredIds(Reply reply) {
        assertThat(reply.status()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        reply.json().get("inferredClueIds").forEach(node -> ids.add(node.asLong()));
        return ids;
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
        investigate(player, sessionId, newRequestId(), E2);
        clearInvocations(sessionActionRepository);
        String requestId = newRequestId();
        CountDownLatch enteringLock = new CountDownLatch(1);
        doAnswer(invocation -> {
            enteringLock.countDown();
            return passThrough(playSessionRepository, invocation);
        }).when(playSessionRepository).findByIdForUpdate(sessionId);

        Reply reply = whileOtherTransactionIsOpen(
                other -> {
                    lockSession(other, sessionId);
                    insertCollectedClue(other, sessionId, E4);
                    insertSuccessAction(other, sessionId, E4, requestId);
                    insertCollectedClue(other, sessionId, I1);
                    insertInferAction(other, sessionId, I1);
                },
                () -> investigate(player, sessionId, requestId, E4),
                enteringLock);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
        assertThat(reply.json().get("message").asText())
                .isEqualTo("단서를 기록했습니다. 모은 단서에서 새로운 추론이 떠올랐습니다!");
        assertThat(inferredIds(reply)).containsExactly(I1);
        verify(sessionActionRepository, never()).save(any(SessionAction.class));
        assertThat(collectedCount(sessionId)).isEqualTo(3);
        assertThat(actionCount(sessionId)).isEqualTo(3);
    }

    /**
     * 서로 다른 세션의 같은 requestId는 잠금이 달라 둘 다 처리에 들어가고, 늦은 쪽은 UNIQUE 충돌이 난다.
     * 롤백한 뒤 재조회에서 남의 기록을 보고 400이 되며, 본문은 다른 requestId 오용과 같다.
     * 로그의 Duplicate entry는 예상한 것이다.
     */
    @Test
    @DisplayName("T20: 다른 세션의 같은 requestId와 insert가 충돌하면 전부 롤백되고 400")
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

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).isEqualTo(REUSED_BODY);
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

    private static void insertInferAction(Connection connection, long sessionId, long clueId)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO session_action
                    (session_id, action_type, clue_id, result, score_delta, dedup_key, request_id, created_at)
                VALUES (?, 'INFER', ?, 'SUCCESS', 0, ?, NULL, '2026-12-05 12:00:00')
                """)) {
            statement.setLong(1, sessionId);
            statement.setLong(2, clueId);
            statement.setString(3, "INF:" + clueId);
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
