package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.metamong.memorytrace.auth.entity.User;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * 마이페이지 기록 (docs/backend_design.md 4.12~4.14). 실제 행동으로 기록을 만들기 위해
 * 게임 행동 테스트의 기반(데이터 정리 포함)을 함께 쓴다.
 */
class MyRecordIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long EEVEE = 9L;
    private static final long NIDORAN = 10L;
    private static final long ZIGZAGOON = 11L;
    private static final long SPEAROW = 12L;

    @Test
    @DisplayName("요약과 목록: 끝난 수사만 집계하고, 목록은 진행 중을 포함해 최신순으로 나눈다")
    void summaryAndList() throws Exception {
        User player = newUser("rec_list");
        long solved = startSession(player, CASE3);
        investigate(player, solved, newRequestId(), E1);
        accuse(player, solved, EEVEE);
        long failed = startSession(player, CASE3);
        accuse(player, failed, NIDORAN);
        accuse(player, failed, ZIGZAGOON);
        long active = startSession(player, CASE3);

        JsonNode summary = ok(player, "/api/me/summary");
        JsonNode first = ok(player, "/api/me/sessions?page=0&size=2");
        JsonNode second = ok(player, "/api/me/sessions?caseId=3&page=1&size=2");

        JsonNode case3 = summary.get(0);
        assertThat(summary).hasSize(1);
        assertThat(case3.get("playCount").asInt()).isEqualTo(2);
        assertThat(case3.get("solvedCount").asInt()).isEqualTo(1);
        assertThat(case3.get("bestScore").asInt()).isEqualTo(100);
        assertThat(case3.get("bestGrade").asText()).isEqualTo("A");
        assertThat(case3.get("lastPlayedAt").isNull()).isFalse();
        assertThat(first.get("totalElements").asInt()).isEqualTo(3);
        assertThat(first.get("content").findValuesAsText("sessionId"))
                .containsExactly(String.valueOf(active), String.valueOf(failed));
        assertThat(first.get("content").get(0).get("endedAt").isNull()).isTrue();
        JsonNode oldest = second.get("content").get(0);
        assertThat(oldest.get("sessionId").asLong()).isEqualTo(solved);
        assertThat(oldest.get("collectedClueCount").asInt()).isEqualTo(1);
        assertThat(oldest.get("totalSceneClueCount").asInt()).isEqualTo(5);
        assertThat(ok(player, "/api/me/sessions?page=2147483647&size=100").get("content")).isEmpty();
        for (String query : List.of("page=-1", "size=0", "size=101", "caseId=0", "page=x")) {
            assertThat(send(player, get("/api/me/sessions?" + query)).status()).as(query).isEqualTo(400);
        }
    }

    @Test
    @DisplayName("타임라인: 처리 순서와 정확한 필드. 진행 중은 409, 남의 수사는 403이며 목록에도 없다")
    void timelineAndOwnership() throws Exception {
        User player = newUser("rec_time");
        User other = newUser("rec_other");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E1);
        send(player, post("/api/sessions/{sessionId}/exclusions", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("requestId", newRequestId(), "clueId", E1, "caseSuspectId", SPEAROW))));
        Reply inProgress = send(player, get("/api/me/sessions/{sessionId}/actions", sessionId));
        accuse(player, sessionId, EEVEE);

        JsonNode timeline = ok(player, "/api/me/sessions/" + sessionId + "/actions");

        assertThat(inProgress.status()).isEqualTo(409);
        assertThat(timeline.findValuesAsText("actionType")).containsExactly("INVESTIGATE", "EXCLUDE", "ACCUSE");
        for (JsonNode row : timeline) {
            List<String> names = new ArrayList<>();
            row.fieldNames().forEachRemaining(names::add);
            assertThat(names).containsExactlyInAnyOrder(
                    "actionType", "clueName", "suspectName", "result", "scoreDelta", "createdAt");
        }
        assertThat(timeline.get(1).get("suspectName").asText()).isEqualTo("깨비참");
        assertThat(timeline.get(2).get("clueName").isNull()).isTrue();
        assertThat(send(other, get("/api/me/sessions/{sessionId}/actions", sessionId)).status()).isEqualTo(403);
        assertThat(ok(other, "/api/me/sessions").get("content")).isEmpty();
    }

    @Test
    @DisplayName("T33-c: 비공개·INVALID 사건도 내 기록은 조회되고, 기록 없는 비공개 사건은 요약에 없다")
    void unavailableCaseRecordsRemainVisible() throws Exception {
        User player = newUser("rec_hidden");
        User newcomer = newUser("rec_new");
        long sessionId = startSession(player, CASE3);
        accuse(player, sessionId, EEVEE);
        jdbc.update("UPDATE case_file SET validation_status = 'INVALID' WHERE case_id = ?", CASE3);

        assertThat(ok(player, "/api/me/summary").findValuesAsText("caseCode")).containsExactly("CASE03");
        assertThat(ok(player, "/api/me/sessions").get("content")).hasSize(1);
        assertThat(ok(player, "/api/me/sessions/" + sessionId + "/actions")).hasSize(1);
        assertThat(ok(player, "/api/sessions/" + sessionId + "/result").get("status").asText())
                .isEqualTo("SOLVED");
        assertThat(ok(newcomer, "/api/me/summary")).isEmpty();
    }

    private void accuse(User player, long sessionId, long caseSuspectId) throws Exception {
        Reply reply = send(player, post("/api/sessions/{sessionId}/accusations", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("requestId", newRequestId(), "caseSuspectId", caseSuspectId))));
        assertThat(reply.status()).isEqualTo(200);
    }

    private JsonNode ok(User player, String path) throws Exception {
        Reply reply = send(player, get(path));
        assertThat(reply.status()).as(path).isEqualTo(200);
        return reply.json();
    }
}
