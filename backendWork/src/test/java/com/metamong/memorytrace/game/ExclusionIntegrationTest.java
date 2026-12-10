package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.metamong.memorytrace.auth.entity.User;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** 증거 배제 (docs/backend_design.md 6.4, 6.6). 샘플 데이터의 CASE 3을 쓴다. */
class ExclusionIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    private static final long E4 = 23L;
    private static final long E5 = 24L;
    private static final long I1 = 25L;
    private static final long EEVEE = 9L;
    private static final long NIDORAN = 10L;
    private static final long ZIGZAGOON = 11L;
    private static final long SPEAROW = 12L;

    @Test
    @DisplayName("E1·E5·I1로 오답 3명이 배제되고 정답은 어느 증거로도 배제되지 않는다")
    void excludesWrongSuspectsOnly() throws Exception {
        User player = newUser("exc_solve");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E1, E5, E2, E4);

        for (long[] pair : new long[][] {{E1, SPEAROW}, {E5, NIDORAN}, {I1, ZIGZAGOON}}) {
            Reply reply = exclude(player, sessionId, newRequestId(), pair[0], pair[1]);
            assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
            assertThat(reply.json().has("rebuttalText")).isFalse();
        }
        for (long clue : List.of(E1, E5, I1)) {
            assertThat(exclude(player, sessionId, newRequestId(), clue, EEVEE).json().get("result").asText())
                    .isEqualTo("FAIL");
        }

        assertThat(sessionRow(sessionId).get("score")).isEqualTo(70);
        assertThat(jdbc.queryForList("""
                SELECT case_suspect_id FROM session_suspect
                WHERE session_id = ? AND status = 'EXCLUDED_BY_EVIDENCE' AND basis_clue_id IS NOT NULL
                ORDER BY case_suspect_id
                """, Long.class, sessionId)).containsExactly(NIDORAN, ZIGZAGOON, SPEAROW);
    }

    @Test
    @DisplayName("T11: 틀린 배제는 0점 아래로 내려가지 않고, 깎이지 않아도 횟수는 늘어난다")
    void scoreNeverGoesBelowZero() throws Exception {
        User player = newUser("exc_floor");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);
        jdbc.update("UPDATE play_session SET score = 5 WHERE session_id = ?", sessionId);

        Reply first = exclude(player, sessionId, newRequestId(), E2, EEVEE);
        Reply second = exclude(player, sessionId, newRequestId(), E2, NIDORAN);

        assertThat(first.json().get("scoreDelta").asInt()).isEqualTo(-5);
        assertThat(first.json().get("rebuttalText").asText()).isEqualTo("나간 방법을 알아야 하네.");
        assertThat(second.json().get("scoreDelta").asInt()).isZero();
        assertThat(sessionRow(sessionId))
                .containsEntry("score", 0)
                .containsEntry("wrong_exclusion_count", 2);
    }

    @Test
    @DisplayName("T3·T17: SUCCESS·FAIL·REJECTED의 재전송은 state 외에 같고 다시 반영되지 않는다. 다른 대상은 400")
    void replaysStoredResults() throws Exception {
        User player = newUser("exc_replay");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E1, E2);

        // 미수집 → FAIL → 같은 조합 → SUCCESS → 빠진 용의자
        long[][] attempts = {{E5, NIDORAN}, {E2, EEVEE}, {E2, EEVEE}, {E1, SPEAROW}, {E2, SPEAROW}};
        String[] requestIds = new String[attempts.length];
        Reply[] originals = new Reply[attempts.length];
        for (int i = 0; i < attempts.length; i++) {
            requestIds[i] = newRequestId();
            originals[i] = exclude(player, sessionId, requestIds[i], attempts[i][0], attempts[i][1]);
        }
        assertThat(originals).extracting(reply -> reply.json().get("result").asText())
                .containsExactly("REJECTED", "FAIL", "REJECTED", "SUCCESS", "REJECTED");
        collect(player, sessionId, E5);
        Map<String, Object> before = sessionRow(sessionId);
        int rows = actionCount(sessionId);

        for (int i = 0; i < attempts.length; i++) {
            Reply replayed = exclude(player, sessionId, requestIds[i], attempts[i][0], attempts[i][1]);
            assertThat(withoutState(replayed)).isEqualTo(withoutState(originals[i]));
        }
        assertThat(exclude(player, sessionId, requestIds[1], E1, EEVEE).status()).isEqualTo(400);
        assertThat(exclude(player, sessionId, requestIds[1], E2, NIDORAN).status()).isEqualTo(400);
        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(sessionId)).isEqualTo(rows);
    }

    @RepeatedTest(3)
    @DisplayName("T5: 같은 requestId의 틀린 배제 동시 2건은 한 번만 감점하고 응답이 같다")
    void sameRequestIdAtTheSameTime() throws Exception {
        User player = newUser("exc_race_same");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);
        String requestId = newRequestId();

        List<Reply> replies = together(
                () -> exclude(player, sessionId, requestId, E2, EEVEE),
                () -> exclude(player, sessionId, requestId, E2, EEVEE));

        assertThat(replies).allSatisfy(reply -> assertThat(reply.status()).isEqualTo(200));
        assertThat(replies.get(1).json()).isEqualTo(replies.get(0).json());
        assertThat(sessionRow(sessionId)).containsEntry("score", 90);
        assertThat(actionCount(sessionId)).isEqualTo(2);
    }

    @RepeatedTest(3)
    @DisplayName("T6: 다른 requestId의 같은 틀린 배제 동시 2건은 FAIL 1건, REJECTED 1건")
    void sameExclusionAtTheSameTime() throws Exception {
        User player = newUser("exc_race_other");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);

        List<Reply> replies = together(
                () -> exclude(player, sessionId, newRequestId(), E2, EEVEE),
                () -> exclude(player, sessionId, newRequestId(), E2, EEVEE));

        assertThat(replies).extracting(reply -> reply.json().get("result").asText())
                .containsExactlyInAnyOrder("FAIL", "REJECTED");
        assertThat(sessionRow(sessionId)).containsEntry("score", 90);
    }

    @Test
    @DisplayName("T33-a: PENDING 사건의 배제는 409이고 아무것도 바뀌지 않는다")
    void unavailableCaseIsBlocked() throws Exception {
        User player = newUser("exc_pending");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);
        jdbc.update("UPDATE case_file SET validation_status = 'PENDING' WHERE case_id = ?", CASE3);
        Map<String, Object> before = sessionRow(sessionId);

        Reply reply = exclude(player, sessionId, newRequestId(), E2, EEVEE);

        assertThat(reply.status()).isEqualTo(409);
        assertThat(reply.json().get("code").asText()).isEqualTo("CASE_UNAVAILABLE");
        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T10(배제): 다른 사건·없는 단서와 용의자는 400, 기록·점수 불변")
    void targetsOutsideTheCaseAreRejected() throws Exception {
        long case1Clue = 1L;
        long case1Suspect = 1L;
        User player = newUser("exc_target");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);
        Map<String, Object> before = sessionRow(sessionId);

        for (long clue : List.of(case1Clue, 999_999L)) {
            Reply reply = exclude(player, sessionId, newRequestId(), clue, EEVEE);
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo("""
                    {"code":"TARGET_NOT_IN_CASE","message":"이 사건의 단서가 아닙니다."}""");
        }
        for (long suspect : List.of(case1Suspect, 999_999L)) {
            Reply reply = exclude(player, sessionId, newRequestId(), E2, suspect);
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo("""
                    {"code":"TARGET_NOT_IN_CASE","message":"이 사건의 용의자가 아닙니다."}""");
        }

        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T9(배제): 종료된 세션의 새 배제는 409이고 아무것도 바뀌지 않는다")
    void endedSessionIsBlocked() throws Exception {
        User player = newUser("exc_ended");
        long sessionId = startSession(player, CASE3);
        collect(player, sessionId, E2);
        jdbc.update("""
                UPDATE play_session SET status = 'FAILED', score = 0, active_flag = NULL,
                    ended_at = '2026-12-05 12:00:00' WHERE session_id = ?
                """, sessionId);
        Map<String, Object> before = sessionRow(sessionId);

        Reply reply = exclude(player, sessionId, newRequestId(), E2, EEVEE);

        assertThat(reply.status()).isEqualTo(409);
        assertThat(reply.json().get("code").asText()).isEqualTo("SESSION_ENDED");
        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    private void collect(User player, long sessionId, long... clueIds) throws Exception {
        for (long clueId : clueIds) {
            assertThat(investigate(player, sessionId, newRequestId(), clueId).status()).isEqualTo(200);
        }
    }

    private Reply exclude(User player, long sessionId, String requestId, long clueId, long caseSuspectId)
            throws Exception {
        return send(player, post("/api/sessions/{sessionId}/exclusions", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("requestId", requestId, "clueId", clueId, "caseSuspectId", caseSuspectId))));
    }

    private static ObjectNode withoutState(Reply reply) {
        ObjectNode copy = ((ObjectNode) reply.json()).deepCopy();
        copy.remove("state");
        return copy;
    }

    private static List<Reply> together(Callable<Reply> first, Callable<Reply> second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CyclicBarrier barrier = new CyclicBarrier(2);
        try {
            List<Future<Reply>> replies = List.of(first, second).stream()
                    .map(call -> executor.submit(() -> {
                        barrier.await(20, TimeUnit.SECONDS);
                        return call.call();
                    }))
                    .toList();
            return List.of(replies.get(0).get(20, TimeUnit.SECONDS), replies.get(1).get(20, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }
}
