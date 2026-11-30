package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import com.fasterxml.jackson.databind.JsonNode;
import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 추론 단서 자동 생성 (docs/backend_design.md 6.7, 11장 2-2). */
class InferenceIntegrationTest extends ActionIntegrationSupport {

    private static final long CASE1 = 1L;
    private static final long CASE2 = 2L;

    private static final long CASE1_E3 = 3L;
    private static final long CASE1_E4 = 4L;
    private static final long CASE1_E5 = 5L;
    private static final long CASE1_E6 = 6L;
    private static final long CASE1_I1 = 9L;

    private static final long CASE2_E1 = 10L;
    private static final long CASE2_E2 = 11L;
    private static final long CASE2_E3 = 12L;
    private static final long CASE2_E4 = 13L;
    private static final long CASE2_E5 = 14L;
    private static final long CASE2_E6 = 15L;
    private static final long CASE2_E7 = 16L;
    private static final long CASE2_I0 = 17L;
    private static final long CASE2_I1 = 18L;
    private static final long CASE2_I2 = 19L;

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    private static final long E4 = 23L;
    private static final long I1 = 25L;

    private static final String INVESTIGATED = "새 단서를 수첩에 기록했습니다.";
    private static final String INFERRED = "단서를 기록했습니다. 모은 단서에서 새로운 추론이 떠올랐습니다!";

    @MockitoSpyBean
    private SessionActionRepository sessionActionRepository;

    @Test
    @DisplayName("CASE 3: E2만으로는 추론이 없고, E4까지 모으면 I1과 INFER 1행이 생긴다")
    void case3Inference() throws Exception {
        User player = newUser("inf_case3");
        long sessionId = startSession(player, CASE3);
        Map<String, Object> before = sessionRow(sessionId);

        Reply first = investigate(player, sessionId, newRequestId(), E2);

        assertThat(first.json().get("message").asText()).isEqualTo(INVESTIGATED);
        assertThat(inferredIds(first)).isEmpty();
        assertThat(inferActions(sessionId)).isEmpty();

        Reply second = investigate(player, sessionId, newRequestId(), E4);

        assertThat(second.status()).isEqualTo(200);
        assertThat(second.json().get("message").asText()).isEqualTo(INFERRED);
        assertThat(ids(second.json().get("newClueIds"))).containsExactly(E4);
        assertThat(inferredIds(second)).containsExactly(I1);
        assertThat(inferActions(sessionId)).singleElement().satisfies(row -> assertThat(row)
                .containsEntry("clue_id", I1)
                .containsEntry("case_suspect_id", null)
                .containsEntry("result", "SUCCESS")
                .containsEntry("score_delta", 0)
                .containsEntry("dedup_key", "INF:25")
                .containsEntry("request_id", null));
        // INFER 행은 그 조사의 INVESTIGATE 행 뒤에 이어진다 (6.6의 재생 근거)
        assertThat(jdbc.queryForList(
                "SELECT action_type FROM session_action WHERE session_id = ? ORDER BY action_id",
                String.class, sessionId))
                .containsExactly("INVESTIGATE", "INVESTIGATE", "INFER");
        assertThat(collectedIds(sessionId)).containsExactly(E2, E4, I1);
        assertThat(sessionRow(sessionId)).isEqualTo(before);
    }

    @Test
    @DisplayName("state에 추론 단서가 일반 단서와 같은 필드로 담기고, 다시 조회해도 남는다")
    void inferenceIsPartOfTheState() throws Exception {
        User player = newUser("inf_state");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);

        Reply reply = investigate(player, sessionId, newRequestId(), E4);

        JsonNode clues = reply.json().get("state").get("clues");
        assertThat(clues).extracting(clue -> clue.get("clueId").asLong()).containsExactly(E2, E4, I1);
        assertThat(clues).extracting(clue -> clue.get("kind").asText())
                .containsExactly("SCENE", "SCENE", "INFERENCE");
        assertThat(clues).allSatisfy(clue -> {
            List<String> fields = new ArrayList<>();
            clue.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).containsExactlyInAnyOrder(
                    "clueId", "clueCode", "kind", "name", "summary", "detailText", "collectedAt");
        });
        // 추론 단서는 현장의 클릭 영역이 아니다
        assertThat(reply.json().get("state").get("sceneAreas")).hasSize(5);
        assertThat(state(player, sessionId).json()).isEqualTo(reply.json().get("state"));
    }

    @Test
    @DisplayName("CASE 3: E2→E4와 E4→E2의 결과가 같다")
    void case3OrderDoesNotMatter() throws Exception {
        for (List<Long> order : List.of(List.of(E2, E4), List.of(E4, E2))) {
            User player = newUser("inf_order_" + order.get(0));
            long sessionId = startSession(player, CASE3);

            List<List<Long>> inferred = investigateAll(player, sessionId, order);

            assertThat(inferred).containsExactly(List.of(), List.of(I1));
            assertThat(collectedIds(sessionId)).containsExactly(E2, E4, I1);
            assertThat(inferredClueIds(sessionId)).containsExactly(I1);
        }
    }

    @Test
    @DisplayName("CASE 2: E3·E4·E5로 I1, 이어서 E6·E7로 I2가 생긴다")
    void case2Chain() throws Exception {
        publish(CASE2);
        User player = newUser("inf_chain");
        long sessionId = startSession(player, CASE2);

        List<List<Long>> inferred = investigateAll(player, sessionId,
                List.of(CASE2_E3, CASE2_E4, CASE2_E5, CASE2_E6, CASE2_E7));

        assertThat(inferred).containsExactly(
                List.of(), List.of(), List.of(CASE2_I1), List.of(), List.of(CASE2_I2));
        assertThat(inferredClueIds(sessionId)).containsExactly(CASE2_I1, CASE2_I2);
    }

    @Test
    @DisplayName("CASE 2: 마지막 선행 단서 한 번의 조사로 I1, I2가 이 순서로 함께 생긴다")
    void case2ChainInOneInvestigation() throws Exception {
        publish(CASE2);
        User player = newUser("inf_at_once");
        long sessionId = startSession(player, CASE2);
        investigateAll(player, sessionId, List.of(CASE2_E6, CASE2_E7, CASE2_E3, CASE2_E4));
        assertThat(inferActions(sessionId)).isEmpty();

        Reply reply = investigate(player, sessionId, newRequestId(), CASE2_E5);

        assertThat(reply.json().get("message").asText()).isEqualTo(INFERRED);
        assertThat(inferredIds(reply)).containsExactly(CASE2_I1, CASE2_I2);
        assertThat(inferredClueIds(sessionId)).containsExactly(CASE2_I1, CASE2_I2);
        assertThat(inferActions(sessionId)).allSatisfy(row -> assertThat(row).containsEntry("request_id", null));
    }

    @Test
    @DisplayName("CASE 2: I1의 선행 단서를 모으는 순서가 달라도 I1·I2의 결과가 같다")
    void case2OrderDoesNotMatter() throws Exception {
        publish(CASE2);
        List<List<Long>> orders = List.of(
                List.of(CASE2_E3, CASE2_E4, CASE2_E5, CASE2_E6, CASE2_E7),
                List.of(CASE2_E5, CASE2_E4, CASE2_E3, CASE2_E6, CASE2_E7),
                List.of(CASE2_E4, CASE2_E6, CASE2_E5, CASE2_E7, CASE2_E3));

        for (int index = 0; index < orders.size(); index++) {
            User player = newUser("inf_case2_" + index);
            long sessionId = startSession(player, CASE2);

            investigateAll(player, sessionId, orders.get(index));

            assertThat(inferredClueIds(sessionId)).containsExactly(CASE2_I1, CASE2_I2);
            assertThat(collectedIds(sessionId)).containsExactly(
                    CASE2_E3, CASE2_E4, CASE2_E5, CASE2_E6, CASE2_E7, CASE2_I1, CASE2_I2);
        }
    }

    @Test
    @DisplayName("CASE 2: E1 + E2로 I0이 생긴다")
    void case2WaterInference() throws Exception {
        publish(CASE2);
        User player = newUser("inf_i0");
        long sessionId = startSession(player, CASE2);

        assertThat(investigateAll(player, sessionId, List.of(CASE2_E1, CASE2_E2)))
                .containsExactly(List.of(), List.of(CASE2_I0));
        assertThat(inferredClueIds(sessionId)).containsExactly(CASE2_I0);
    }

    @Test
    @DisplayName("CASE 1: E3·E4·E5·E6으로 I1이 생긴다")
    void case1Inference() throws Exception {
        publish(CASE1);
        User player = newUser("inf_case1");
        long sessionId = startSession(player, CASE1);

        assertThat(investigateAll(player, sessionId, List.of(CASE1_E3, CASE1_E4, CASE1_E5, CASE1_E6)))
                .containsExactly(List.of(), List.of(), List.of(), List.of(CASE1_I1));
        assertThat(inferredClueIds(sessionId)).containsExactly(CASE1_I1);
    }

    @Test
    @DisplayName("이미 생긴 추론은 다음 조사와 거절된 재조사에서 다시 생기지 않는다")
    void inferenceIsCreatedOnlyOnce() throws Exception {
        User player = newUser("inf_once");
        long sessionId = startSession(player, CASE3);
        investigateAll(player, sessionId, List.of(E2, E4));

        Reply another = investigate(player, sessionId, newRequestId(), E1);
        Reply rejected = investigate(player, sessionId, newRequestId(), E4);

        assertThat(another.json().get("message").asText()).isEqualTo(INVESTIGATED);
        assertThat(inferredIds(another)).isEmpty();
        assertThat(rejected.json().get("result").asText()).isEqualTo("REJECTED");
        assertThat(rejected.json().has("inferredClueIds")).isFalse();
        assertThat(inferredClueIds(sessionId)).containsExactly(I1);
        assertThat(collectedIds(sessionId)).containsExactly(E1, E2, E4, I1);
    }

    @Test
    @DisplayName("같은 requestId 재전송: 추론을 다시 만들지 않고 처음과 같은 inferredClueIds·message를 돌려준다")
    void replayDoesNotInferAgain() throws Exception {
        User player = newUser("inf_replay");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);
        String requestId = newRequestId();
        Reply first = investigate(player, sessionId, requestId, E4);

        Reply replayed = investigate(player, sessionId, requestId, E4);

        assertThat(inferredIds(first)).containsExactly(I1);
        assertThat(replayed.status()).isEqualTo(200);
        assertThat(inferredIds(replayed)).containsExactly(I1);
        assertThat(replayed.json().get("message").asText()).isEqualTo(INFERRED);
        assertThat(replayed.json().get("state")).isEqualTo(first.json().get("state"));
        assertThat(actionCount(sessionId)).isEqualTo(3);
        assertThat(collectedCount(sessionId)).isEqualTo(3);
        assertThat(inferredClueIds(sessionId)).containsExactly(I1);
    }

    @Test
    @DisplayName("INFER 저장에 실패하면 그 조사도 함께 롤백된다 (같은 트랜잭션)")
    void failedInferenceRollsBackTheInvestigation() throws Exception {
        User player = newUser("inf_rollback");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);
        doThrow(new IllegalStateException("INFER 저장 실패를 흉내 낸 예외"))
                .when(sessionActionRepository)
                .save(argThat((SessionAction action) -> action != null && action.getActionType() == ActionType.INFER));

        Reply reply = investigate(player, sessionId, newRequestId(), E4);

        assertThat(reply.status()).isEqualTo(500);
        // 앞서 저장한 E4의 session_clue·INVESTIGATE 행과 I1의 session_clue가 모두 남지 않는다
        assertThat(collectedIds(sessionId)).containsExactly(E2);
        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    /** 샘플의 I2는 I1을 필요로 한다. 반대 방향을 하나 더해 I1과 I2가 서로를 기다리게 한다. */
    @Test
    @Timeout(value = 60, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("순환하는 선행 관계의 추론은 생성되지 않고, 조사는 오류 없이 끝난다")
    void cyclicPrerequisitesNeverBlockInvestigation() throws Exception {
        publish(CASE2);
        User player = newUser("inf_cycle");
        long sessionId = startSession(player, CASE2);
        jdbc.update("INSERT INTO clue_prerequisite (clue_id, required_clue_id) VALUES (?, ?)", CASE2_I1, CASE2_I2);
        try {
            List<List<Long>> inferred = investigateAll(player, sessionId, LongStream
                    .rangeClosed(CASE2_E1, CASE2_E7).boxed().toList());

            assertThat(inferred.stream().flatMap(List::stream)).containsExactly(CASE2_I0);
            assertThat(inferredClueIds(sessionId)).containsExactly(CASE2_I0);
            assertThat(collectedCount(sessionId)).isEqualTo(8);
        } finally {
            deletePrerequisite(CASE2_I1, CASE2_I2);
        }
    }

    /** 순서대로 조사하고, 조사마다 응답의 inferredClueIds를 돌려준다. 모두 200 SUCCESS여야 한다. */
    private List<List<Long>> investigateAll(User player, long sessionId, List<Long> clueIds) throws Exception {
        List<List<Long>> inferred = new ArrayList<>();
        for (long clueId : clueIds) {
            Reply reply = investigate(player, sessionId, newRequestId(), clueId);
            assertThat(reply.status()).isEqualTo(200);
            assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
            inferred.add(inferredIds(reply));
        }
        return inferred;
    }

    private static List<Long> inferredIds(Reply reply) {
        return ids(reply.json().get("inferredClueIds"));
    }

    private static List<Long> ids(JsonNode array) {
        assertThat(array).isNotNull();
        List<Long> ids = new ArrayList<>();
        array.forEach(node -> ids.add(node.asLong()));
        return ids;
    }

    private List<Map<String, Object>> inferActions(long sessionId) {
        return jdbc.queryForList("""
                SELECT clue_id, case_suspect_id, result, score_delta, dedup_key, request_id
                FROM session_action WHERE session_id = ? AND action_type = 'INFER' ORDER BY action_id
                """, sessionId);
    }

    /** INFER 행의 단서 ID. 생성한 순서 */
    private List<Long> inferredClueIds(long sessionId) {
        return jdbc.queryForList("""
                SELECT clue_id FROM session_action
                WHERE session_id = ? AND action_type = 'INFER' ORDER BY action_id
                """, Long.class, sessionId);
    }

    /** session_clue의 단서 ID. 중복 행이 있으면 목록에 그대로 나타난다. */
    private List<Long> collectedIds(long sessionId) {
        return jdbc.queryForList(
                "SELECT clue_id FROM session_clue WHERE session_id = ? ORDER BY clue_id", Long.class, sessionId);
    }

    /** 사건 데이터를 지우므로 테스트 DB인지 확인한 연결을 쓴다 (9.4). */
    private void deletePrerequisite(long clueId, long requiredClueId) throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            verifyTestDatabase(connection);
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM clue_prerequisite WHERE clue_id = " + clueId
                        + " AND required_clue_id = " + requiredClueId);
            }
        }
    }
}
