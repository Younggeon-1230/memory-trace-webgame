package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.auth.repository.UserRepository;
import com.metamong.memorytrace.auth.service.UserPrincipal;
import com.metamong.memorytrace.testdb.IntegrationTestSupport;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 게임 행동 통합 테스트의 공통 기반. 행동 트랜잭션의 격리 수준과 REQUIRES_NEW 재생을 그대로 확인해야 하므로
 * 테스트에 @Transactional을 붙이지 않는다. 데이터를 실제로 commit하고, 끝나면 이 테스트가 만든 회원의
 * 데이터만 지우며 사건 상태를 원래대로 돌린다 (docs/backend_design.md 9.3, 9.4).
 */
@AutoConfigureMockMvc
abstract class ActionIntegrationSupport extends IntegrationTestSupport {

    /** 이 테스트들이 만드는 회원의 아이디 앞부분. 삭제 대상을 고르는 기준이다. */
    private static final String USER_PREFIX = "act_";

    protected static final long CASE3 = 3L;

    @Autowired
    protected MockMvc mockMvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected UserRepository users;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected DataSource dataSource;

    private List<Map<String, Object>> originalCases;

    protected record Reply(int status, String body, JsonNode json) {
    }

    @BeforeEach
    void rememberCasesAndPublishCase3() {
        originalCases = jdbc.queryForList("SELECT case_id, is_enabled, validation_status FROM case_file");
        publish(CASE3);
    }

    @AfterEach
    void removeOwnDataAndRestoreCases() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            verifyTestDatabase(connection);
            String myUsers = "SELECT user_id FROM users WHERE login_id LIKE 'act!_%' ESCAPE '!'";
            String mySessions = "SELECT session_id FROM play_session WHERE user_id IN (" + myUsers + ")";
            try (Statement statement = connection.createStatement()) {
                for (String table : List.of("session_action", "session_clue", "session_suspect")) {
                    statement.executeUpdate("DELETE FROM " + table + " WHERE session_id IN (" + mySessions + ")");
                }
                statement.executeUpdate("DELETE FROM play_session WHERE user_id IN (" + myUsers + ")");
                statement.executeUpdate("DELETE FROM users WHERE login_id LIKE 'act!_%' ESCAPE '!'");
            }
        }
        for (Map<String, Object> row : originalCases) {
            jdbc.update("UPDATE case_file SET is_enabled = ?, validation_status = ? WHERE case_id = ?",
                    row.get("is_enabled"), row.get("validation_status"), row.get("case_id"));
        }
    }

    protected void publish(long caseId) {
        jdbc.update("UPDATE case_file SET is_enabled = TRUE, validation_status = 'VALID' WHERE case_id = ?",
                caseId);
    }

    protected User newUser(String name) {
        return users.saveAndFlush(User.signUp(USER_PREFIX + name, "not-used-in-this-test", "행동탐정",
                LocalDateTime.of(2026, 11, 28, 12, 0)));
    }

    protected long startSession(User account, long caseId) throws Exception {
        Reply reply = send(account, post("/api/cases/{caseId}/sessions", caseId));
        assertThat(reply.status()).isEqualTo(201);
        return reply.json().get("sessionId").asLong();
    }

    protected static String newRequestId() {
        return UUID.randomUUID().toString();
    }

    protected Reply investigate(User account, long sessionId, String requestId, long clueId) throws Exception {
        return send(account, post("/api/sessions/{sessionId}/investigations", sessionId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("requestId", requestId, "clueId", clueId))));
    }

    protected Reply state(User account, long sessionId) throws Exception {
        return send(account, get("/api/sessions/{sessionId}", sessionId));
    }

    protected Reply send(User account, MockHttpServletRequestBuilder request) throws Exception {
        var response = mockMvc.perform(request.with(user(UserPrincipal.from(account)))).andReturn().getResponse();
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        return new Reply(response.getStatus(), body, objectMapper.readTree(body));
    }

    protected int actionCount(long sessionId) {
        return count("session_action", sessionId);
    }

    protected int collectedCount(long sessionId) {
        return count("session_clue", sessionId);
    }

    private int count(String table, long sessionId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE session_id = ?", Integer.class, sessionId);
    }

    /** 행동으로 바뀔 수 있는 세션 값 */
    protected Map<String, Object> sessionRow(long sessionId) {
        return jdbc.queryForMap("""
                SELECT status, score, wrong_exclusion_count, accusation_count, bonus_awarded, grade, ended_at
                FROM play_session WHERE session_id = ?
                """, sessionId);
    }
}
