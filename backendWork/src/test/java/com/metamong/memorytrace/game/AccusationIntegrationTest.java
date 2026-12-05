package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

/** 최종 지목과 결과 (docs/backend_design.md 6.5, 4.11). 샘플 데이터의 CASE 3을 쓴다. */
class AccusationIntegrationTest extends ActionIntegrationSupport {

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
    @DisplayName("T1: CASE 3 완주는 110점 S이고, 결과 API에 정답과 배제 근거가 나온다")
    void solvesCaseWithBonus() throws Exception {
        User player = newUser("acc_s");
        long sessionId = startSession(player, CASE3);
        for (long clue : List.of(E1, E5, E2, E4)) {
            investigate(player, sessionId, newRequestId(), clue);
        }
        for (long[] pair : new long[][] {{E1, SPEAROW}, {E5, NIDORAN}, {I1, ZIGZAGOON}}) {
            exclude(player, sessionId, pair[0], pair[1]);
        }
        Reply inProgress = result(player, sessionId);

        Reply accused = accuse(player, sessionId, newRequestId(), EEVEE);

        assertThat(inProgress.status()).isEqualTo(409);
        assertThat(inProgress.json().get("code").asText()).isEqualTo("SESSION_IN_PROGRESS");
        assertThat(accused.json().get("result").asText()).isEqualTo("SUCCESS");
        assertThat(accused.json().get("scoreDelta").asInt()).isEqualTo(10);
        assertThat(accused.json().get("bonusAwarded").asBoolean()).isTrue();
        assertThat(sessionRow(sessionId)).containsEntry("status", "SOLVED").containsEntry("score", 110)
                .containsEntry("grade", "S");
        assertThat(jdbc.queryForObject(
                "SELECT active_flag FROM play_session WHERE session_id = ?", Integer.class, sessionId)).isNull();

        Reply result = result(player, sessionId);
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.json().get("answer").get("nameKo").asText()).isEqualTo("이브이");
        assertThat(result.json().get("truthText").asText()).isNotBlank();
        assertThat(result.json().get("exclusions")).hasSize(3)
                .allSatisfy(row -> assertThat(row.get("basisClueName").isNull()).isFalse());
        assertThat(result(newUser("acc_other"), sessionId).status()).isEqualTo(403);
    }

    @Test
    @DisplayName("T12·T4: 두 번 틀리면 FAILED 0점, 등급 없음. 수사를 끝낸 지목의 재전송은 처음 결과")
    void failsAfterTwoMisses() throws Exception {
        User player = newUser("acc_fail");
        long sessionId = startSession(player, CASE3);
        String firstId = newRequestId();
        String lastId = newRequestId();

        Reply first = accuse(player, sessionId, firstId, NIDORAN);
        Reply rejected = accuse(player, sessionId, newRequestId(), NIDORAN);
        Reply last = accuse(player, sessionId, lastId, ZIGZAGOON);

        assertThat(first.json().get("result").asText()).isEqualTo("FAIL");
        assertThat(first.json().get("scoreDelta").asInt()).isEqualTo(-30);
        assertThat(first.json().has("bonusAwarded")).isFalse();
        // 진행 중 응답에는 정답과 진상이 없다
        assertThat(first.body()).doesNotContain("answer", "truthText", "motiveText", "twistText");
        assertThat(rejected.json().get("result").asText()).isEqualTo("REJECTED");
        assertThat(last.json().get("scoreDelta").asInt()).isEqualTo(-30);
        assertThat(sessionRow(sessionId)).containsEntry("status", "FAILED").containsEntry("score", 0)
                .containsEntry("accusation_count", 2).containsEntry("grade", null);

        for (Map.Entry<String, Reply> original : Map.of(firstId, first, lastId, last).entrySet()) {
            long suspect = original.getKey().equals(firstId) ? NIDORAN : ZIGZAGOON;
            Reply replayed = accuse(player, sessionId, original.getKey(), suspect);
            assertThat(replayed.status()).isEqualTo(200);
            assertThat(withoutState(replayed)).isEqualTo(withoutState(original.getValue()));
        }
        assertThat(accuse(player, sessionId, newRequestId(), EEVEE).status()).isEqualTo(409);
        assertThat(result(player, sessionId).json().get("grade").isNull()).isTrue();
        assertThat(actionCount(sessionId)).isEqualTo(3);
    }

    @Test
    @DisplayName("보너스 없는 정답: 감점 없으면 100점 A, 한 번 틀렸으면 70점 B")
    void solvesWithoutBonus() throws Exception {
        User player = newUser("acc_grade");
        long clean = startSession(player, CASE3);
        Reply solved = accuse(player, clean, newRequestId(), EEVEE);
        long retry = startSession(player, CASE3);
        accuse(player, retry, newRequestId(), NIDORAN);
        accuse(player, retry, newRequestId(), EEVEE);

        assertThat(solved.json().get("bonusAwarded").asBoolean()).isFalse();
        assertThat(sessionRow(clean)).containsEntry("score", 100).containsEntry("grade", "A");
        assertThat(sessionRow(retry)).containsEntry("score", 70).containsEntry("grade", "B");
    }

    @RepeatedTest(3)
    @DisplayName("T5: 수사를 끝내는 같은 requestId의 지목 동시 2건은 한 번만 반영되고 응답이 같다")
    void lastAccusationAtTheSameTime() throws Exception {
        User player = newUser("acc_race");
        long sessionId = startSession(player, CASE3);
        accuse(player, sessionId, newRequestId(), NIDORAN);
        String requestId = newRequestId();

        List<Reply> replies = together(
                () -> accuse(player, sessionId, requestId, ZIGZAGOON),
                () -> accuse(player, sessionId, requestId, ZIGZAGOON));

        assertThat(replies).allSatisfy(reply -> assertThat(reply.status()).isEqualTo(200));
        assertThat(replies.get(1).json()).isEqualTo(replies.get(0).json());
        assertThat(sessionRow(sessionId)).containsEntry("accusation_count", 2);
        assertThat(actionCount(sessionId)).isEqualTo(2);
    }

    private Reply accuse(User player, long sessionId, String requestId, long caseSuspectId) throws Exception {
        return send(player, post("/api/sessions/{sessionId}/accusations", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("requestId", requestId, "caseSuspectId", caseSuspectId))));
    }

    private void exclude(User player, long sessionId, long clueId, long caseSuspectId) throws Exception {
        Reply reply = send(player, post("/api/sessions/{sessionId}/exclusions", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "requestId", newRequestId(), "clueId", clueId, "caseSuspectId", caseSuspectId))));
        assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
    }

    private Reply result(User player, long sessionId) throws Exception {
        return send(player, get("/api/sessions/{sessionId}/result", sessionId));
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
