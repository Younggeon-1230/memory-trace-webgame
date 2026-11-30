package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.metamong.memorytrace.auth.entity.User;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.entity.ActionResult;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.service.ActionCommand;
import com.metamong.memorytrace.game.service.ActionReplayService;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 같은 requestId 재전송의 재생 (docs/backend_design.md 6.6, 6.8, 11장 2-3): T3, T17, T20의 재생, T21의 조사 부분. */
class ReplayIntegrationTest extends ActionIntegrationSupport {

    private static final long CASE2 = 2L;
    private static final long CASE2_E1 = 10L;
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
    private static final String REUSED_BODY = """
            {"code":"VALIDATION_ERROR","message":"이미 사용된 requestId입니다."}""";

    @Autowired
    private ActionReplayService replayService;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoSpyBean
    private SessionActionRepository sessionActionRepository;

    @Test
    @DisplayName("T3: 추론이 생긴 조사의 재생은 state를 뺀 필드가 첫 응답과 같고 행이 늘지 않는다")
    void investigationWithInference() throws Exception {
        User player = newUser("rp_inferred");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);
        String requestId = newRequestId();
        Reply first = investigate(player, sessionId, requestId, E4);

        Reply replayed = investigate(player, sessionId, requestId, E4);

        assertThat(first.json().get("message").asText()).isEqualTo(INFERRED);
        assertSameExceptState(replayed, first);
        assertThat(ids(replayed.json().get("inferredClueIds"))).containsExactly(I1);
        assertThat(replayed.json().get("state")).isEqualTo(first.json().get("state"));
        assertThat(actionCount(sessionId)).isEqualTo(3);
        assertThat(collectedCount(sessionId)).isEqualTo(3);
    }

    @Test
    @DisplayName("T3: 추론이 없는 조사와 REJECTED 조사의 재생")
    void investigationWithoutInferenceAndRejected() throws Exception {
        User player = newUser("rp_plain");
        long sessionId = startSession(player, CASE3);
        String successId = newRequestId();
        Reply success = investigate(player, sessionId, successId, E1);
        String rejectedId = newRequestId();
        Reply rejected = investigate(player, sessionId, rejectedId, E1);

        Reply replayedSuccess = investigate(player, sessionId, successId, E1);
        Reply replayedRejected = investigate(player, sessionId, rejectedId, E1);

        assertThat(success.json().get("message").asText()).isEqualTo(INVESTIGATED);
        assertSameExceptState(replayedSuccess, success);
        assertThat(replayedSuccess.json().get("inferredClueIds")).isEmpty();
        assertThat(rejected.json().get("message").asText()).isEqualTo("이미 조사한 곳입니다.");
        assertSameExceptState(replayedRejected, rejected);
        assertThat(replayedRejected.json().has("newClueIds")).isFalse();
        assertThat(replayedRejected.json().has("inferredClueIds")).isFalse();
        assertThat(actionCount(sessionId)).isEqualTo(2);
        assertThat(collectedCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("CASE 2: I1 → I2 연쇄가 생긴 조사의 재생은 생성 순서대로 두 개. 이후 행동이 있어도 같고 state는 지금 상태")
    void chainedInferenceReplayedAfterLaterActions() throws Exception {
        publish(CASE2);
        User player = newUser("rp_chain");
        long sessionId = startSession(player, CASE2);
        for (long clueId : List.of(CASE2_E6, CASE2_E7, CASE2_E3, CASE2_E4)) {
            investigate(player, sessionId, newRequestId(), clueId);
        }
        String requestId = newRequestId();
        Reply first = investigate(player, sessionId, requestId, CASE2_E5);
        // 뒤의 조사가 만든 추론(I0)은 앞 조사의 재생에 들어가지 않는다
        investigate(player, sessionId, newRequestId(), CASE2_E1);
        investigate(player, sessionId, newRequestId(), 11L);
        int rows = actionCount(sessionId);

        Reply replayed = investigate(player, sessionId, requestId, CASE2_E5);

        assertThat(ids(first.json().get("inferredClueIds"))).containsExactly(CASE2_I1, CASE2_I2);
        assertSameExceptState(replayed, first);
        assertThat(replayed.json().get("state")).isEqualTo(state(player, sessionId).json());
        assertThat(replayed.json().get("state")).isNotEqualTo(first.json().get("state"));
        assertThat(actionCount(sessionId)).isEqualTo(rows);
    }

    /**
     * action_id는 모든 세션이 함께 쓴다. 두 세션의 행이 번갈아 발급된 상태를 SQL로 만든다.
     * 세션으로 제한하지 않으면 남의 INFER(I0)가 섞이고, 남의 INVESTIGATE에서 목록이 끊긴다.
     */
    @Test
    @DisplayName("재생의 추론 목록에 다른 세션의 행이 섞이거나 끼어들어 끊기지 않는다")
    void otherSessionsRowsDoNotLeakIntoTheReplay() throws Exception {
        publish(CASE2);
        User player = newUser("rp_mine");
        User other = newUser("rp_other");
        long mine = startSession(player, CASE2);
        long theirs = startSession(other, CASE2);
        String requestId = newRequestId();

        insertInvestigation(mine, CASE2_E5, requestId);
        insertInference(theirs, CASE2_I0);
        insertInvestigation(theirs, CASE2_E6, newRequestId());
        insertInference(mine, CASE2_I1);
        insertInference(theirs, CASE2_I1);
        insertInference(mine, CASE2_I2);
        // 내 다음 조사부터는 이 조사의 결과가 아니다
        insertInvestigation(mine, CASE2_E1, newRequestId());
        insertInference(mine, CASE2_I0);

        Reply replayed = investigate(player, mine, requestId, CASE2_E5);

        assertThat(replayed.status()).isEqualTo(200);
        assertThat(ids(replayed.json().get("inferredClueIds"))).containsExactly(CASE2_I1, CASE2_I2);
    }

    @Test
    @DisplayName("T17: 배제에 쓴 requestId로 조사하면 400. 배제 재생 자리는 아직 명확한 예외")
    void requestIdOfAnotherActionType() throws Exception {
        User player = newUser("rp_type");
        long sessionId = startSession(player, CASE3);
        long suspectId = jdbc.queryForObject(
                "SELECT MIN(case_suspect_id) FROM case_suspect WHERE case_id = ?", Long.class, CASE3);
        String requestId = newRequestId();
        jdbc.update("""
                INSERT INTO session_action (session_id, action_type, clue_id, case_suspect_id, result,
                    score_delta, dedup_key, request_id, created_at)
                VALUES (?, 'EXCLUDE', ?, ?, 'FAIL', -10, ?, ?, '2026-12-05 12:00:00')
                """, sessionId, E1, suspectId, "EXC:" + E1 + ":" + suspectId, requestId);

        Reply reply = investigate(player, sessionId, requestId, E1);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).isEqualTo(REUSED_BODY);
        assertThat(actionCount(sessionId)).isEqualTo(1);
        assertThat(collectedCount(sessionId)).isZero();
        assertThatThrownBy(() -> replayService.replay(
                ActionCommand.exclude(player.getId(), sessionId, requestId, E1, suspectId)))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("3-3");
    }

    /**
     * 같은 세션은 잠금으로 직렬화되어 이 충돌이 자연스럽게 생기지 않는다. 처리 전의 requestId 확인 두 번만
     * "없음"으로 만들어, 실제 DB의 UNIQUE 충돌 → 롤백 → 재조회를 그대로 지나가게 한다.
     */
    @Test
    @DisplayName("T20: insert가 충돌하고 같은 요청의 기록이 있으면, 롤백한 뒤 처음 결과를 재생한다")
    void insertConflictReplaysTheRecordedResult() throws Exception {
        User player = newUser("rp_conflict");
        long sessionId = startSession(player, CASE3);
        investigate(player, sessionId, newRequestId(), E2);
        String requestId = newRequestId();
        Reply first = investigate(player, sessionId, requestId, E4);
        doReturn(false).when(sessionActionRepository).existsByRequestId(requestId);

        Reply replayed = investigate(player, sessionId, requestId, E4);

        // 앞의 두 번과, 이번에 REJECTED로 저장하려다 충돌한 한 번
        verify(sessionActionRepository, times(4)).save(any(SessionAction.class));
        assertSameExceptState(replayed, first);
        assertThat(actionCount(sessionId)).isEqualTo(3);
        assertThat(collectedCount(sessionId)).isEqualTo(3);
    }

    @Test
    @DisplayName("T20: insert가 충돌하고 기록이 다른 요청이면 400, 그 처리의 변경은 남지 않는다")
    void insertConflictWithADifferentTargetIs400() throws Exception {
        User player = newUser("rp_conflict_400");
        long sessionId = startSession(player, CASE3);
        String requestId = newRequestId();
        investigate(player, sessionId, requestId, E2);
        doReturn(false).when(sessionActionRepository).existsByRequestId(requestId);

        Reply reply = investigate(player, sessionId, requestId, E4);

        assertThat(reply.status()).isEqualTo(400);
        assertThat(reply.body()).isEqualTo(REUSED_BODY);
        assertThat(actionCount(sessionId)).isEqualTo(1);
        assertThat(collectedCount(sessionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("T21: 재생 빈은 새 트랜잭션이라 바깥의 미commit 행을 보지 않고, 바깥이 롤백 전용이어도 동작한다")
    void replayRunsInItsOwnTransaction() throws Exception {
        User player = newUser("rp_t21");
        long sessionId = startSession(player, CASE3);
        String committed = newRequestId();
        investigate(player, sessionId, committed, E1);
        String uncommitted = newRequestId();

        assertThat(AopUtils.isAopProxy(replayService)).isTrue();
        new TransactionTemplate(transactionManager).executeWithoutResult(outer -> {
            insertInvestigation(sessionId, E2, uncommitted);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM session_action WHERE request_id = ?",
                    Integer.class, uncommitted)).as("바깥 트랜잭션에는 보인다").isEqualTo(1);

            assertThat(replayService.replayIfRecorded(
                    ActionCommand.investigate(player.getId(), sessionId, uncommitted, E2))).isEmpty();

            outer.setRollbackOnly();
            ActionResponse replayed = replayService.replay(
                    ActionCommand.investigate(player.getId(), sessionId, committed, E1));
            assertThat(replayed.result()).isEqualTo(ActionResult.SUCCESS);
            assertThat(replayed.newClueIds()).containsExactly(E1);
        });

        assertThat(actionCount(sessionId)).isEqualTo(1);
    }

    private void insertInvestigation(long sessionId, long clueId, String requestId) {
        jdbc.update("""
                INSERT INTO session_action
                    (session_id, action_type, clue_id, result, score_delta, dedup_key, request_id, created_at)
                VALUES (?, 'INVESTIGATE', ?, 'SUCCESS', 0, ?, ?, '2026-12-05 12:00:00')
                """, sessionId, clueId, "INV:" + clueId, requestId);
    }

    private void insertInference(long sessionId, long clueId) {
        jdbc.update("""
                INSERT INTO session_action
                    (session_id, action_type, clue_id, result, score_delta, dedup_key, request_id, created_at)
                VALUES (?, 'INFER', ?, 'SUCCESS', 0, ?, NULL, '2026-12-05 12:00:00')
                """, sessionId, clueId, "INF:" + clueId);
    }

    /** 두 응답은 state를 빼고 필드 구성과 값이 같다. */
    private static void assertSameExceptState(Reply actual, Reply expected) {
        assertThat(actual.status()).isEqualTo(expected.status()).isEqualTo(200);
        assertThat(withoutState(actual.json())).isEqualTo(withoutState(expected.json()));
    }

    private static JsonNode withoutState(JsonNode response) {
        ObjectNode copy = response.deepCopy();
        copy.remove("state");
        return copy;
    }

    private static List<Long> ids(JsonNode array) {
        assertThat(array).isNotNull();
        List<Long> ids = new ArrayList<>();
        array.forEach(node -> ids.add(node.asLong()));
        return ids;
    }
}
