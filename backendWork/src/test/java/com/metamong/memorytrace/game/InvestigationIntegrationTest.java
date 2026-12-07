package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.metamong.memorytrace.auth.entity.User;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;

/** 현장 조사와 행동 공통 흐름 (11장 2-1): T7, T9, T10, T33-a의 조사 부분과 requestId 중복. */
class InvestigationIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    /** CASE 3의 추론 단서 */
    private static final long I1 = 25L;
    private static final long CASE1_SCENE = 1L;
    private static final long CASE1_INFERENCE = 9L;

    private static final String REUSED_BODY = """
            {"code":"VALIDATION_ERROR","message":"이미 사용된 requestId입니다."}""";
    private static final String NOT_OWNER_BODY = """
            {"code":"NOT_SESSION_OWNER","message":"다른 탐정의 수사 기록입니다."}""";
    private static final String ENDED_BODY = """
            {"code":"SESSION_ENDED","message":"이미 종료된 수사입니다."}""";
    private static final String UNAVAILABLE_BODY = """
            {"code":"CASE_UNAVAILABLE","message":"지금은 이 사건의 수사를 진행할 수 없습니다. 나중에 다시 확인해 주세요."}""";

    @Test
    @DisplayName("정상 조사: SUCCESS, session_clue·session_action 각 1행, 점수 불변")
    void successfulInvestigation() throws Exception {
        User player = newUser("success");
        long sessionId = startSession(player, CASE3);
        Map<String, Object> before = sessionRow(sessionId);
        String requestId = newRequestId();

        // 대문자로 보내도 소문자로 저장한다
        Reply reply = investigate(player, sessionId, requestId.toUpperCase(Locale.ROOT), E1);

        assertThat(reply.status()).isEqualTo(200);
        assertSuccessShape(reply, E1);
        assertThat(reply.json().get("message").asText()).isEqualTo("새 단서를 수첩에 기록했습니다.");
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(jdbc.queryForMap("""
                SELECT action_type, clue_id, case_suspect_id, result, score_delta, dedup_key, request_id
                FROM session_action WHERE session_id = ?
                """, sessionId))
                .containsEntry("action_type", "INVESTIGATE")
                .containsEntry("clue_id", E1)
                .containsEntry("case_suspect_id", null)
                .containsEntry("result", "SUCCESS")
                .containsEntry("score_delta", 0)
                .containsEntry("dedup_key", "INV:20")
                .containsEntry("request_id", requestId);
        assertThat(sessionRow(sessionId)).isEqualTo(before);
        assertNoHiddenContent(reply, E1);
        // 응답의 state는 새로 조회한 상태와 같다
        assertThat(reply.json().get("state")).isEqualTo(state(player, sessionId).json());
    }

    @Test
    @DisplayName("수집한 단서를 새 requestId로 조사: REJECTED, 감점·dedup_key 없음. 재전송도 REJECTED")
    void alreadyCollectedIsRejected() throws Exception {
        User player = newUser("rejected");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E1);
        Map<String, Object> before = sessionRow(sessionId);
        String requestId = newRequestId();

        Reply rejected = investigate(player, sessionId, requestId, E1);
        Reply replayed = investigate(player, sessionId, requestId, E1);

        assertRejectedShape(rejected, E1);
        assertThat(rejected.json().get("message").asText()).isEqualTo("이미 조사한 곳입니다.");
        assertRejectedShape(replayed, E1);
        assertThat(replayed.json().get("message")).isEqualTo(rejected.json().get("message"));
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(actionCount(sessionId)).isEqualTo(2);
        assertThat(jdbc.queryForMap(
                "SELECT result, score_delta, dedup_key FROM session_action WHERE request_id = ?", requestId))
                .containsEntry("result", "REJECTED")
                .containsEntry("score_delta", 0)
                .containsEntry("dedup_key", null);
        assertThat(sessionRow(sessionId)).isEqualTo(before);
    }

    @Test
    @DisplayName("같은 requestId 재전송: 다시 실행하지 않고 200과 처음 결과")
    void sameRequestIdIsNotExecutedAgain() throws Exception {
        User player = newUser("replay");
        long sessionId = startSession(player, CASE3);
        String requestId = newRequestId();
        Reply first = investigate(player, sessionId, requestId, E1);

        Reply second = investigate(player, sessionId, requestId.toUpperCase(Locale.ROOT), E1);

        assertThat(second.status()).isEqualTo(200);
        assertSuccessShape(second, E1);
        assertThat(second.json().get("scoreDelta")).isEqualTo(first.json().get("scoreDelta"));
        assertThat(second.json().get("message")).isEqualTo(first.json().get("message"));
        assertThat(second.json().get("state")).isEqualTo(first.json().get("state"));
        assertNoHiddenContent(second, E1);
        assertThat(actionCount(sessionId)).isEqualTo(1);
        assertThat(collectedCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("requestId 오용 400: 이유(대상·내 다른 세션·남의 것)에 관계없이 본문이 같고 저장 내용이 없다")
    void reusedRequestIdForAnotherRequest() throws Exception {
        publish(1L);
        User player = newUser("misuse");
        User other = newUser("misuse_other");
        long mySession = startSession(player, CASE3);
        long myOtherSession = startSession(player, 1L);
        long otherSession = startSession(other, CASE3);
        String mine = newRequestId();
        String theirs = newRequestId();
        investigate(player, mySession, mine, E1);
        investigate(other, otherSession, theirs, E2);

        List<Reply> replies = List.of(
                investigate(player, mySession, mine, E2),
                investigate(player, myOtherSession, mine, CASE1_SCENE),
                investigate(player, mySession, theirs, E2));

        assertThat(replies).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo(REUSED_BODY);
        });
        assertThat(actionCount(mySession)).isEqualTo(1);
        assertThat(collectedCount(mySession)).isEqualTo(1);
        assertThat(actionCount(myOtherSession)).isZero();
        assertThat(collectedCount(myOtherSession)).isZero();
        assertThat(actionCount(otherSession)).isEqualTo(1);
    }

    @Test
    @DisplayName("T7: 남의 세션은 403. 기존 requestId와 미사용 requestId의 본문이 같고 행이 늘지 않는다")
    void foreignSessionIsForbidden() throws Exception {
        User owner = newUser("t7_owner");
        User stranger = newUser("t7_stranger");
        long ownerSession = startSession(owner, CASE3);
        long strangerSession = startSession(stranger, CASE3);
        String ownerRequest = newRequestId();
        String strangerRequest = newRequestId();
        investigate(owner, ownerSession, ownerRequest, E1);
        investigate(stranger, strangerSession, strangerRequest, E1);

        List<Reply> replies = List.of(
                investigate(stranger, ownerSession, newRequestId(), E2),
                investigate(stranger, ownerSession, ownerRequest, E1),
                investigate(stranger, ownerSession, strangerRequest, E1),
                state(stranger, ownerSession));

        assertThat(replies).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(403);
            assertThat(reply.body()).isEqualTo(NOT_OWNER_BODY);
        });
        assertThat(actionCount(ownerSession)).isEqualTo(1);
        assertThat(collectedCount(ownerSession)).isEqualTo(1);
        assertThat(actionCount(strangerSession)).isEqualTo(1);
    }

    @Test
    @DisplayName("없는 세션은 404. 이미 쓴 requestId여도 세션 확인이 먼저다")
    void missingSessionIs404() throws Exception {
        User player = newUser("missing");
        long sessionId = startSession(player, CASE3);
        String used = newRequestId();
        investigate(player, sessionId, used, E1);

        Reply unused = investigate(player, 999_999L, newRequestId(), E1);
        Reply reused = investigate(player, 999_999L, used, E1);

        assertThat(unused.status()).isEqualTo(404);
        assertThat(reused.status()).isEqualTo(404);
        assertThat(reused.body()).isEqualTo(unused.body());
    }

    @Test
    @DisplayName("T9: 종료된 세션의 새 행동은 409, 기록 없음. 처리했던 requestId는 저장 결과")
    void endedSession() throws Exception {
        User player = newUser("t9");
        long sessionId = startSession(player, CASE3);
        String processed = newRequestId();
        investigate(player, sessionId, processed, E1);
        end(sessionId);

        Reply fresh = investigate(player, sessionId, newRequestId(), E2);
        Reply replayed = investigate(player, sessionId, processed, E1);

        assertThat(fresh.status()).isEqualTo(409);
        assertThat(fresh.body()).isEqualTo(ENDED_BODY);
        assertThat(replayed.status()).isEqualTo(200);
        assertSuccessShape(replayed, E1);
        assertThat(replayed.json().get("state").get("status").asText()).isEqualTo("FAILED");
        assertThat(actionCount(sessionId)).isEqualTo(1);
        assertThat(collectedCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T33-a: 비공개여도 VALID면 조사할 수 있다")
    void disabledButValidCaseIsPlayable() throws Exception {
        User player = newUser("t33_disabled");
        long sessionId = startSession(player, CASE3);
        jdbc.update("UPDATE case_file SET is_enabled = FALSE WHERE case_id = ?", CASE3);

        Reply reply = investigate(player, sessionId, newRequestId(), E1);

        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "INVALID"})
    @DisplayName("T33-a: PENDING·INVALID 사건의 조사는 409(같은 본문), 기록·점수 불변. 재생은 가능")
    void unvalidatedCaseBlocksActions(String validationStatus) throws Exception {
        User owner = newUser("t33_owner");
        User stranger = newUser("t33_stranger");
        long sessionId = startSession(owner, CASE3);
        String processed = newRequestId();
        investigate(owner, sessionId, processed, E1);
        Map<String, Object> before = sessionRow(sessionId);
        jdbc.update("UPDATE case_file SET validation_status = ? WHERE case_id = ?", validationStatus, CASE3);

        Reply blocked = investigate(owner, sessionId, newRequestId(), E2);
        Reply replayed = investigate(owner, sessionId, processed, E1);
        Reply foreign = investigate(stranger, sessionId, newRequestId(), E2);

        assertThat(blocked.status()).isEqualTo(409);
        assertThat(blocked.body()).isEqualTo(UNAVAILABLE_BODY);
        assertThat(replayed.status()).isEqualTo(200);
        assertThat(replayed.json().get("result").asText()).isEqualTo("SUCCESS");
        // 남의 세션으로는 사건 상태를 알 수 없다
        assertThat(foreign.body()).isEqualTo(NOT_OWNER_BODY);
        assertThat(actionCount(sessionId)).isEqualTo(1);
        assertThat(collectedCount(sessionId)).isEqualTo(1);
        assertThat(sessionRow(sessionId)).isEqualTo(before);

        // 종료된 세션이면 SESSION_ENDED가 먼저다
        end(sessionId);
        assertThat(investigate(owner, sessionId, newRequestId(), E2).body()).isEqualTo(ENDED_BODY);
    }

    @Test
    @DisplayName("T10: 다른 사건·없는 단서는 같은 400, 추론 단서 조사도 400. 기록 없음")
    void invalidTargets() throws Exception {
        User player = newUser("t10");
        long sessionId = startSession(player, CASE3);

        List<Reply> outsiders = List.of(
                investigate(player, sessionId, newRequestId(), CASE1_SCENE),
                investigate(player, sessionId, newRequestId(), CASE1_INFERENCE),
                investigate(player, sessionId, newRequestId(), 999_999L));
        Reply inference = investigate(player, sessionId, newRequestId(), I1);

        assertThat(outsiders).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo("""
                    {"code":"TARGET_NOT_IN_CASE","message":"이 사건의 단서가 아닙니다."}""");
        });
        assertThat(inference.status()).isEqualTo(400);
        assertThat(inference.body()).isEqualTo("""
                {"code":"TARGET_NOT_IN_CASE","message":"현장에서 조사할 수 있는 곳이 아닙니다."}""");
        assertThat(actionCount(sessionId)).isZero();
        assertThat(collectedCount(sessionId)).isZero();
    }

    @Test
    @DisplayName("requestId가 없거나 UUID v4가 아니면 400, 기록 없음")
    void invalidRequestIdOverHttp() throws Exception {
        User player = newUser("bad_id");
        long sessionId = startSession(player, CASE3);

        Reply wrong = investigate(player, sessionId, "8f1c2a3b-4d5e-1f60-9a1b-2c3d4e5f6a7b", E1);
        Reply missing = send(player, post("/api/sessions/{sessionId}/investigations", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"clueId\":20}"));

        assertThat(List.of(wrong, missing)).allSatisfy(reply -> {
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.body()).isEqualTo("""
                    {"code":"VALIDATION_ERROR","message":"requestId가 필요합니다."}""");
        });
        assertThat(actionCount(sessionId)).isZero();
    }

    @Test
    @DisplayName("play_session을 읽는 첫 SQL은 join 없는 FOR UPDATE다 (6.2의 2단계)")
    void lockQueryIsTheFirstReadOfTheSession() throws Exception {
        User player = newUser("lock_sql");
        long sessionId = startSession(player, CASE3);
        Logger sqlLogger = (Logger) LoggerFactory.getLogger("org.hibernate.SQL");
        Level originalLevel = sqlLogger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        sqlLogger.addAppender(appender);
        sqlLogger.setLevel(Level.DEBUG);
        try {
            assertThat(investigate(player, sessionId, newRequestId(), E1).status()).isEqualTo(200);
        } finally {
            sqlLogger.setLevel(originalLevel);
            sqlLogger.detachAppender(appender);
        }

        // 지연 로딩까지 잡도록 호출한 메서드가 아니라 실행한 SQL을 본다
        List<String> sessionReads = appender.list.stream()
                .map(event -> event.getFormattedMessage().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "))
                .filter(sql -> sql.startsWith("select") && sql.contains(" play_session "))
                .toList();
        assertThat(sessionReads).isNotEmpty();
        assertThat(sessionReads.get(0)).contains(" for update").doesNotContain(" join ");
    }

    /** 3-4 전에는 지목 API가 없으므로 SQL로 수사를 끝낸다. */
    private void end(long sessionId) {
        jdbc.update("""
                UPDATE play_session SET status = 'FAILED', score = 0, active_flag = NULL,
                    ended_at = '2026-12-05 12:00:00' WHERE session_id = ?
                """, sessionId);
    }

    private static void assertSuccessShape(Reply reply, long clueId) {
        assertThat(reply.status()).isEqualTo(200);
        assertThat(fieldNames(reply.json())).containsExactlyInAnyOrder(
                "result", "scoreDelta", "message", "newClueIds", "inferredClueIds", "state");
        assertThat(reply.json().get("result").asText()).isEqualTo("SUCCESS");
        assertThat(reply.json().get("scoreDelta").asInt()).isZero();
        assertThat(reply.json().get("newClueIds")).extracting(JsonNode::asLong).containsExactly(clueId);
        assertThat(reply.json().get("inferredClueIds")).isEmpty();
        assertStateKeys(reply.json().get("state"), clueId);
    }

    private static void assertRejectedShape(Reply reply, long collectedClueId) {
        assertThat(reply.status()).isEqualTo(200);
        assertThat(fieldNames(reply.json())).containsExactlyInAnyOrder("result", "scoreDelta", "message", "state");
        assertThat(reply.json().get("result").asText()).isEqualTo("REJECTED");
        assertThat(reply.json().get("scoreDelta").asInt()).isZero();
        assertStateKeys(reply.json().get("state"), collectedClueId);
    }

    /** state의 키 집합이 정확히 일치한다. 필드가 늘면 실패한다 (4.15). */
    private static void assertStateKeys(JsonNode state, long collectedClueId) {
        assertThat(fieldNames(state)).containsExactlyInAnyOrder("sessionId", "status", "score", "accusationsLeft",
                "wrongExclusionCount", "case", "sceneAreas", "clues", "traceDictionary", "suspects");
        assertThat(fieldNames(state.get("case"))).containsExactlyInAnyOrder(
                "caseId", "caseCode", "title", "briefing", "sceneImagePath");
        assertThat(state.get("sceneAreas")).hasSize(5).allSatisfy(area -> {
            assertThat(fieldNames(area)).containsExactlyInAnyOrder("clueId", "x", "y", "w", "h", "collected");
            assertThat(area.get("collected").asBoolean()).isEqualTo(area.get("clueId").asLong() == collectedClueId);
        });
        assertThat(state.get("clues")).hasSize(1).allSatisfy(clue -> {
            assertThat(fieldNames(clue)).containsExactlyInAnyOrder(
                    "clueId", "clueCode", "kind", "name", "summary", "detailText", "collectedAt");
            assertThat(clue.get("clueId").asLong()).isEqualTo(collectedClueId);
        });
        assertThat(state.get("traceDictionary")).isNotEmpty().allSatisfy(entry ->
                assertThat(fieldNames(entry)).containsExactly("basisText"));
        assertThat(state.get("suspects")).hasSize(4).allSatisfy(suspect -> {
            assertThat(fieldNames(suspect)).containsExactlyInAnyOrder("caseSuspectId", "pokemonId", "nameKo",
                    "spritePath", "heightM", "weightKg", "types", "color", "shape", "traits", "pokedexText",
                    "suspicionText", "status", "basisClueId");
            assertThat(suspect.get("traits")).allSatisfy(trait ->
                    assertThat(fieldNames(trait)).containsExactlyInAnyOrder("traitCode", "description"));
        });
    }

    /** 수집하지 않은 단서의 내용, 진상·동기·반전, 반박 문구가 응답 어디에도 없다. */
    private void assertNoHiddenContent(Reply reply, long collectedClueId) {
        List<String> hidden = new ArrayList<>();
        jdbc.queryForMap("SELECT truth_text, motive_text, twist_text FROM case_file WHERE case_id = ?", CASE3)
                .values().forEach(value -> hidden.add(String.valueOf(value)));
        hidden.addAll(jdbc.queryForList(
                "SELECT rebuttal_text FROM clue WHERE case_id = ? AND rebuttal_text IS NOT NULL",
                String.class, CASE3));
        for (String column : List.of("summary", "detail_text")) {
            hidden.addAll(jdbc.queryForList(
                    "SELECT " + column + " FROM clue WHERE case_id = ? AND clue_id <> ?",
                    String.class, CASE3, collectedClueId));
        }
        assertThat(reply.body()).doesNotContain(hidden.toArray(String[]::new));
        // 단서 이름은 공개하는 특징 설명에도 나올 수 있어, 값 전체가 같은 문자열이 있는지 본다
        List<String> hiddenNames = jdbc.queryForList(
                "SELECT name FROM clue WHERE case_id = ? AND clue_id <> ?", String.class, CASE3, collectedClueId);
        assertThat(reply.json().findValuesAsText("name")).doesNotContainAnyElementsOf(hiddenNames);
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
