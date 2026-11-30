package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.cases.entity.CluePrerequisite;
import com.metamong.memorytrace.cases.repository.CluePrerequisiteRepository;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.entity.SessionClue;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.repository.SessionClueRepository;
import com.metamong.memorytrace.game.service.InferenceService;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 샘플 데이터로는 만들 수 없는 두 경우만 본다. CASE 1~3의 추론 생성은 InferenceIntegrationTest에서 확인한다.
 * 샘플의 CASE 2 연쇄(I1 → I2)는 표시 순서와 의존 순서가 같아 한 바퀴에 끝난다.
 */
class InferenceServiceTest {

    private static final long CASE_ID = 7L;
    private static final long SESSION_ID = 1L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 5, 12, 0);

    private final ClueRepository clues = mock(ClueRepository.class);
    private final CluePrerequisiteRepository prerequisites = mock(CluePrerequisiteRepository.class);
    private final SessionClueRepository sessionClues = mock(SessionClueRepository.class);
    private final SessionActionRepository actions = mock(SessionActionRepository.class);
    private final InferenceService service = new InferenceService(clues, prerequisites, sessionClues, actions);

    @Test
    @DisplayName("선행 조건이 하나도 없는 추론 단서는 생성하지 않는다")
    void inferenceWithoutPrerequisiteIsNotCreated() {
        Clue scene = clue(1L, ClueKind.SCENE);
        Clue orphan = clue(2L, ClueKind.INFERENCE);
        given(List.of(scene, orphan), List.of(), List.of(scene));

        assertThat(service.collect(session(), NOW)).isEmpty();

        verify(sessionClues, never()).save(any(SessionClue.class));
        verify(actions, never()).save(any(SessionAction.class));
    }

    @Test
    @DisplayName("표시 순서가 앞인 추론이 뒤의 추론을 필요로 하면 다음 바퀴에서 생성한다")
    void laterInferenceUnlocksAnEarlierOne() {
        Clue scene = clue(1L, ClueKind.SCENE);
        Clue dependent = clue(2L, ClueKind.INFERENCE);
        Clue basis = clue(3L, ClueKind.INFERENCE);
        // 리포지토리가 돌려주는 순서(표시 순서)는 dependent가 먼저다
        given(List.of(scene, dependent, basis),
                List.of(requires(dependent, basis), requires(basis, scene)),
                List.of(scene));

        assertThat(service.collect(session(), NOW)).containsExactly(3L, 2L);
    }

    private void given(List<Clue> caseClues, List<CluePrerequisite> casePrerequisites, List<Clue> collected) {
        List<SessionClue> rows = collected.stream()
                .map(clue -> SessionClue.collected(null, clue, NOW))
                .toList();
        when(clues.findByCaseIdWithRule(CASE_ID)).thenReturn(caseClues);
        when(prerequisites.findByCaseId(CASE_ID)).thenReturn(casePrerequisites);
        when(sessionClues.findBySessionId(SESSION_ID)).thenReturn(rows);
    }

    private static PlaySession session() {
        CaseFile caseFile = mock(CaseFile.class);
        when(caseFile.getId()).thenReturn(CASE_ID);
        PlaySession session = mock(PlaySession.class);
        when(session.getId()).thenReturn(SESSION_ID);
        when(session.getCaseFile()).thenReturn(caseFile);
        return session;
    }

    private static Clue clue(long id, ClueKind kind) {
        Clue clue = mock(Clue.class);
        when(clue.getId()).thenReturn(id);
        when(clue.getKind()).thenReturn(kind);
        return clue;
    }

    private static CluePrerequisite requires(Clue target, Clue required) {
        CluePrerequisite prerequisite = mock(CluePrerequisite.class);
        when(prerequisite.getClue()).thenReturn(target);
        when(prerequisite.getRequiredClue()).thenReturn(required);
        return prerequisite;
    }
}
