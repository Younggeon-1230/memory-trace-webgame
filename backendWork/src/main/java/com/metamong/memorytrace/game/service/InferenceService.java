package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.cases.repository.CluePrerequisiteRepository;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.game.entity.PlaySession;
import com.metamong.memorytrace.game.entity.SessionAction;
import com.metamong.memorytrace.game.entity.SessionClue;
import com.metamong.memorytrace.game.repository.SessionActionRepository;
import com.metamong.memorytrace.game.repository.SessionClueRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추론 단서 자동 생성 (docs/backend_design.md 6.7). 단서를 새로 얻은 행동의 트랜잭션 안에서만 부른다.
 * 요청 정보에는 의존하지 않는다. 호출하는 쪽이 세션 행을 잠근 상태여야 같은 추론이 두 번 생기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class InferenceService {

    private final ClueRepository clueRepository;
    private final CluePrerequisiteRepository cluePrerequisiteRepository;
    private final SessionClueRepository sessionClueRepository;
    private final SessionActionRepository sessionActionRepository;

    /**
     * 선행 단서를 모두 모은 추론 단서를, 더 생기지 않을 때까지 수집한다.
     * 선행 조건이 하나도 없는 추론 단서는 생성하지 않는다.
     *
     * @return 새로 수집한 추론 단서 ID. 생성한 순서(바퀴 순서, 한 바퀴 안에서는 display_order, clue_id)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> collect(PlaySession session, LocalDateTime now) {
        Long caseId = session.getCaseFile().getId();
        List<Clue> inferences = clueRepository.findByCaseIdWithRule(caseId).stream()
                .filter(clue -> clue.getKind() == ClueKind.INFERENCE)
                .toList();
        Map<Long, List<Long>> requiredIds = cluePrerequisiteRepository.findByCaseId(caseId).stream()
                .collect(Collectors.groupingBy(prerequisite -> prerequisite.getClue().getId(),
                        Collectors.mapping(prerequisite -> prerequisite.getRequiredClue().getId(),
                                Collectors.toList())));
        Set<Long> collected = sessionClueRepository.findBySessionId(session.getId()).stream()
                .map(row -> row.getClue().getId())
                .collect(Collectors.toSet());

        List<Long> created = new ArrayList<>();
        // 새로 생기는 바퀴는 추론 단서 수를 넘을 수 없고, 마지막에 아무것도 생기지 않는 바퀴가 한 번 더 있다.
        // 선행 관계가 DAG라는 것은 검증기(3-2) 전에는 보장되지 않아 상한을 둔다
        for (int round = 0; round <= inferences.size(); round++) {
            boolean changed = false;
            for (Clue inference : inferences) {
                List<Long> required = requiredIds.getOrDefault(inference.getId(), List.of());
                if (collected.contains(inference.getId()) || required.isEmpty()
                        || !collected.containsAll(required)) {
                    continue;
                }
                sessionClueRepository.save(SessionClue.collected(session, inference, now));
                sessionActionRepository.save(SessionAction.inferred(session, inference, now));
                collected.add(inference.getId());
                created.add(inference.getId());
                changed = true;
            }
            if (!changed) {
                return List.copyOf(created);
            }
        }
        throw new IllegalStateException("추론 단서 생성이 끝나지 않습니다. caseId=" + caseId);
    }
}
