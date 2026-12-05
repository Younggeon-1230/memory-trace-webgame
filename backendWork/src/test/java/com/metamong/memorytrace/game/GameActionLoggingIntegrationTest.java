package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.game.service.GameActionFacade;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;

/**
 * 게임 행동 로깅 (docs/backend_design.md 6.12). 응답과 DB가 Aspect에 영향받지 않는지는
 * 응답 본문과 행을 비교하는 기존 조사 테스트들이 Aspect가 적용된 상태로 통과하는 것으로 확인한다.
 */
@ExtendWith(OutputCaptureExtension.class)
class GameActionLoggingIntegrationTest extends ActionIntegrationSupport {

    private static final long E1 = 20L;
    private static final long E2 = 21L;
    private static final long E4 = 23L;

    private static final String ACTION = "INVESTIGATE clue=\\d+";
    private static final String OUTCOME = "(?:(?:SUCCESS|FAIL|REJECTED) [+-]\\d+ (?:처리|재생)|[A-Z_]+)";
    /** 로그에 남겨도 되는 모양의 전부. 여기에 맞지 않는 [GAME] 줄이 있으면 실패한다. */
    private static final List<Pattern> ALLOWED_LINES = List.of(
            Pattern.compile("\\[GAME]\\[before] investigate user=\\d+ session=\\d+ " + ACTION
                    + " req=[0-9a-f]{8}"),
            Pattern.compile("\\[GAME]\\[afterReturning] investigate session=\\d+ -> " + OUTCOME),
            Pattern.compile("\\[GAME]\\[afterThrowing] investigate session=\\d+ -> " + OUTCOME),
            Pattern.compile("\\[GAME]\\[after] END action=INVESTIGATE user=\\d+ session=\\d+ (?:처리|재생)"),
            Pattern.compile("\\[GAME]\\[around] session=\\d+ user=\\d+ " + ACTION + " -> " + OUTCOME + " \\(\\d+ms\\)"));
    private static final Pattern GAME_LINE = Pattern.compile("\\[GAME].*");

    @Autowired
    private GameActionFacade gameActionFacade;

    @Test
    @DisplayName("Facade는 AOP 프록시다")
    void facadeIsProxied() {
        assertThat(AopUtils.isAopProxy(gameActionFacade)).isTrue();
    }

    @Test
    @DisplayName("성공·REJECTED·재생이 각각 남고, requestId는 앞 8자리만 남는다")
    void successRejectedAndReplay(CapturedOutput output) throws Exception {
        User player = newUser("log_flow");
        long sessionId = startSession(player, CASE3);
        String requestId = newRequestId();
        String rejectedId = newRequestId();

        investigate(player, sessionId, requestId, E1);
        investigate(player, sessionId, rejectedId, E1);
        investigate(player, sessionId, requestId, E1);

        List<String> lines = gameLines(output);
        assertAllAllowed(lines);
        assertThat(lines).hasSize(12);
        assertThat(lines.get(0)).isEqualTo("[GAME][before] investigate user=" + player.getId() + " session="
                + sessionId + " INVESTIGATE clue=20 req=" + requestId.substring(0, 8));
        assertThat(summaries(lines)).satisfiesExactly(
                line -> assertThat(line).contains("session=" + sessionId + " user=" + player.getId()
                        + " INVESTIGATE clue=20 -> SUCCESS +0 처리 ("),
                line -> assertThat(line).contains("-> REJECTED +0 처리 ("),
                line -> assertThat(line).contains("-> SUCCESS +0 재생 ("));
        assertThat(output.getAll()).doesNotContain(requestId, rejectedId);
    }

    @Test
    @DisplayName("4xx 오류는 코드가 남고, HTTP 상태와 본문은 그대로다")
    void clientErrors(CapturedOutput output) throws Exception {
        User owner = newUser("log_owner");
        User stranger = newUser("log_stranger");
        long sessionId = startSession(owner, CASE3);

        Reply foreign = investigate(stranger, sessionId, newRequestId(), E1);
        Reply outside = investigate(owner, sessionId, newRequestId(), 1L);
        jdbc.update("""
                UPDATE play_session SET status = 'FAILED', score = 0, active_flag = NULL,
                    ended_at = '2026-12-05 12:00:00' WHERE session_id = ?
                """, sessionId);
        Reply ended = investigate(owner, sessionId, newRequestId(), E2);

        assertThat(foreign.status()).isEqualTo(403);
        assertThat(foreign.body()).isEqualTo("""
                {"code":"NOT_SESSION_OWNER","message":"다른 탐정의 수사 기록입니다."}""");
        assertThat(outside.status()).isEqualTo(400);
        assertThat(outside.body()).isEqualTo("""
                {"code":"TARGET_NOT_IN_CASE","message":"이 사건의 단서가 아닙니다."}""");
        assertThat(ended.status()).isEqualTo(409);
        assertThat(ended.body()).isEqualTo("""
                {"code":"SESSION_ENDED","message":"이미 종료된 수사입니다."}""");
        List<String> lines = gameLines(output);
        assertAllAllowed(lines);
        assertThat(summaries(lines)).satisfiesExactly(
                line -> assertThat(line).contains("-> NOT_SESSION_OWNER ("),
                line -> assertThat(line).contains("-> TARGET_NOT_IN_CASE ("),
                line -> assertThat(line).contains("-> SESSION_ENDED ("));
        assertThat(lines).filteredOn(line -> line.startsWith("[GAME][afterThrowing]")).hasSize(3);
        assertThat(actionCount(sessionId)).isZero();
    }

    @Test
    @DisplayName("추론이 생기는 조사의 로그에 정답·진상·판정 규칙·단서 이름이 없다")
    void noAnswerOrRuleInLogs(CapturedOutput output) throws Exception {
        User player = newUser("log_secret");
        long sessionId = startSession(player, CASE3);

        investigate(player, sessionId, newRequestId(), E2);
        String requestId = newRequestId();
        Reply inferred = investigate(player, sessionId, requestId, E4);
        investigate(player, sessionId, requestId, E4);

        assertThat(inferred.json().get("inferredClueIds")).hasSize(1);
        List<String> lines = gameLines(output);
        assertAllAllowed(lines);
        // 한글이 깨지면 아래의 "없다" 확인이 의미 없으므로 먼저 확인한다
        assertThat(output.getAll()).contains("처리", "재생");

        List<String> secrets = new ArrayList<>();
        jdbc.queryForMap("""
                SELECT c.truth_text, c.motive_text, c.twist_text, p.name_ko, p.name_en
                FROM case_file c JOIN pokemon p ON p.pokemon_id = c.answer_pokemon_id
                WHERE c.case_id = ?
                """, CASE3).values().forEach(value -> secrets.add(String.valueOf(value)));
        secrets.addAll(jdbc.queryForList("SELECT basis_text FROM evidence_rule", String.class));
        secrets.addAll(jdbc.queryForList("SELECT name FROM clue WHERE case_id = ?", String.class, CASE3));
        assertThat(output.getAll()).doesNotContain(secrets.toArray(String[]::new));
        // 짧은 규칙 값은 다른 로그에 우연히 나올 수 있어 [GAME] 줄에서만 본다
        List<String> ruleWords = new ArrayList<>(jdbc.queryForList(
                "SELECT condition_type FROM evidence_rule", String.class));
        ruleWords.addAll(List.of("quadruped", "brown", "answer", "truth", "rule"));
        assertThat(lines).allSatisfy(line ->
                assertThat(line).doesNotContain(ruleWords.toArray(String[]::new)));
    }

    @Test
    @DisplayName("가입·로그인에는 [GAME] 로그가 없고, 로그에 비밀번호가 없다")
    void authApisAreNotLogged(CapturedOutput output) throws Exception {
        String password = "Log-Check-Pw-93751";
        String signup = objectMapper.writeValueAsString(
                Map.of("loginId", "act_log_auth", "password", password, "nickname", "로그탐정"));
        String login = objectMapper.writeValueAsString(
                Map.of("loginId", "act_log_auth", "password", password));

        int signupStatus = mockMvc.perform(post("/api/auth/signup")
                .contentType(MediaType.APPLICATION_JSON).content(signup)).andReturn().getResponse().getStatus();
        int loginStatus = mockMvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON).content(login)).andReturn().getResponse().getStatus();

        assertThat(signupStatus).isEqualTo(201);
        assertThat(loginStatus).isEqualTo(200);
        assertThat(output.getAll()).doesNotContain("[GAME]", password);
    }

    /** 캡처한 출력에서 [GAME]부터 줄 끝까지 */
    private static List<String> gameLines(CapturedOutput output) {
        List<String> lines = new ArrayList<>();
        Matcher matcher = GAME_LINE.matcher(output.getAll());
        while (matcher.find()) {
            lines.add(matcher.group().stripTrailing());
        }
        return lines;
    }

    private static List<String> summaries(List<String> lines) {
        return lines.stream().filter(line -> line.startsWith("[GAME][around] session=")).toList();
    }

    private static void assertAllAllowed(List<String> lines) {
        assertThat(lines).isNotEmpty().allSatisfy(line -> assertThat(ALLOWED_LINES)
                .as("허용한 형식의 로그여야 한다: %s", line)
                .anyMatch(pattern -> pattern.matcher(line).matches()));
    }
}
