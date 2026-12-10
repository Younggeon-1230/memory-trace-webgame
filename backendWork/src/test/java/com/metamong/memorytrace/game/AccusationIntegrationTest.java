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

    @Test
    @DisplayName("T10(지목): 다른 사건·없는 용의자는 400, 지목 횟수·점수 불변")
    void suspectOutsideTheCaseIsRejected() throws Exception {
        long case1Suspect = 1L;
        User player = newUser("acc_target");
        long sessionId = startSession(player, CASE3);
        Map<String, Object> before = sessionRow(sessionId);

        for (long suspect : List.of(case1Suspect, 999_999L)) {
            Reply reply = accuse(player, sessionId, newRequestId(), suspect);
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo("""
                    {"code":"TARGET_NOT_IN_CASE","message":"이 사건의 용의자가 아닙니다."}""");
        }

        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertThat(actionCount(sessionId)).isZero();
    }

    @Test
    @DisplayName("T3(정답 지목): 보너스를 받은 지목의 재전송은 처음과 같고, 보너스·지목 횟수가 다시 반영되지 않는다")
    void replaysSolvingAccusationWithoutAddingBonusAgain() throws Exception {
        User player = newUser("acc_replay");
        long sessionId = startSession(player, CASE3);
        for (long clue : List.of(E1, E5, E2, E4)) {
            investigate(player, sessionId, newRequestId(), clue);
        }
        for (long[] pair : new long[][] {{E1, SPEAROW}, {E5, NIDORAN}, {I1, ZIGZAGOON}}) {
            exclude(player, sessionId, pair[0], pair[1]);
        }
        String requestId = newRequestId();
        Reply original = accuse(player, sessionId, requestId, EEVEE);
        Map<String, Object> before = sessionRow(sessionId);
        int rows = actionCount(sessionId);

        Reply replayed = accuse(player, sessionId, requestId, EEVEE);

        assertThat(original.json().get("bonusAwarded").asBoolean()).isTrue();
        assertThat(replayed.status()).isEqualTo(200);
        assertThat(replayed.json()).isEqualTo(original.json());
        assertThat(sessionRow(sessionId)).isEqualTo(before)
                .containsEntry("score", 110).containsEntry("accusation_count", 1);
        assertThat(actionCount(sessionId)).isEqualTo(rows);
    }

    @RepeatedTest(5)
    @DisplayName("T6(지목·배제): 마지막 오답의 배제와 정답 지목이 동시에 오면, 먼저 처리한 순서대로 보너스가 정해진다")
    void solvingAccusationAndLastExclusionAtTheSameTime() throws Exception {
        User player = newUser("acc_race_bonus");
        long sessionId = startSession(player, CASE3);
        for (long clue : List.of(E1, E5, E2, E4)) {
            investigate(player, sessionId, newRequestId(), clue);
        }
        exclude(player, sessionId, E1, SPEAROW);
        exclude(player, sessionId, E5, NIDORAN);
        // 조사 4 + 추론 1 + 배제 2
        assertThat(actionCount(sessionId)).isEqualTo(7);

        List<Reply> replies = together(
                () -> sendExclusion(player, sessionId, I1, ZIGZAGOON),
                () -> accuse(player, sessionId, newRequestId(), EEVEE));
        Reply exclusion = replies.get(0);
        Reply accusation = replies.get(1);

        assertThat(accusation.status()).isEqualTo(200);
        assertThat(accusation.json().get("result").asText()).isEqualTo("SUCCESS");
        if (exclusion.status() == 200) {
            // 배제가 먼저: 오답 3명이 모두 배제되어 보너스를 받는다
            assertThat(exclusion.json().get("result").asText()).isEqualTo("SUCCESS");
            assertThat(accusation.json().get("bonusAwarded").asBoolean()).isTrue();
            assertThat(sessionRow(sessionId)).containsEntry("score", 110).containsEntry("grade", "S");
            assertThat(actionCount(sessionId)).isEqualTo(9);
        } else {
            // 지목이 먼저: 수사가 끝났으므로 배제는 반영되지 않는다
            assertThat(exclusion.status()).isEqualTo(409);
            assertThat(exclusion.json().get("code").asText()).isEqualTo("SESSION_ENDED");
            assertThat(accusation.json().get("bonusAwarded").asBoolean()).isFalse();
            assertThat(sessionRow(sessionId)).containsEntry("score", 100).containsEntry("grade", "A");
            assertThat(actionCount(sessionId)).isEqualTo(8);
        }
    }

    @RepeatedTest(5)
    @DisplayName("T6(지목·배제): 같은 용의자의 배제와 오답 지목이 동시에 오면 하나만 반영된다")
    void wrongAccusationAndExclusionOfTheSameSuspectAtTheSameTime() throws Exception {
        User player = newUser("acc_race_same");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E1);

        List<Reply> replies = together(
                () -> sendExclusion(player, sessionId, E1, SPEAROW),
                () -> accuse(player, sessionId, newRequestId(), SPEAROW));
        Reply exclusion = replies.get(0);
        Reply accusation = replies.get(1);

        assertThat(replies).allSatisfy(reply -> assertThat(reply.status()).isEqualTo(200));
        if (exclusion.json().get("result").asText().equals("SUCCESS")) {
            // 배제가 먼저: 지목은 거절되고 감점과 지목 횟수가 없다
            assertThat(accusation.json().get("result").asText()).isEqualTo("REJECTED");
            assertThat(sessionRow(sessionId)).containsEntry("score", 100).containsEntry("accusation_count", 0);
        } else {
            // 지목이 먼저: 오답으로 빠진 용의자는 배제할 수 없다
            assertThat(exclusion.json().get("result").asText()).isEqualTo("REJECTED");
            assertThat(accusation.json().get("result").asText()).isEqualTo("FAIL");
            assertThat(sessionRow(sessionId)).containsEntry("score", 70).containsEntry("accusation_count", 1);
        }
        assertThat(actionCount(sessionId)).isEqualTo(3);
    }

    private Reply accuse(User player, long sessionId, String requestId, long caseSuspectId) throws Exception {
        return send(player, post("/api/sessions/{sessionId}/accusations", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("requestId", requestId, "caseSuspectId", caseSuspectId))));
    }

    private void exclude(User player, long sessionId, long clueId, long caseSuspectId) throws Exception {
        assertThat(sendExclusion(player, sessionId, clueId, caseSuspectId).json().get("result").asText())
                .isEqualTo("SUCCESS");
    }

    private Reply sendExclusion(User player, long sessionId, long clueId, long caseSuspectId) throws Exception {
        return send(player, post("/api/sessions/{sessionId}/exclusions", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "requestId", newRequestId(), "clueId", clueId, "caseSuspectId", caseSuspectId))));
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
