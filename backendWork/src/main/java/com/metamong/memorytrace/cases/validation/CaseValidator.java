package com.metamong.memorytrace.cases.validation;

import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.cases.validation.CaseDefinition.ClueDefinition;
import com.metamong.memorytrace.cases.validation.CaseDefinition.Prerequisite;
import com.metamong.memorytrace.cases.validation.CaseDefinition.Suspect;
import com.metamong.memorytrace.judge.JudgeRegistry;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * 사건 하나를 검사한다 (docs/backend_design.md 7.2, 7.3). DB를 쓰지 않으며 위반은 값으로 돌려준다.
 * A(데이터 무결성)에 위반이 있으면 B(사건 논리)는 검사하지 않는다. 판정은 게임과 같은 판정기를 쓴다.
 */
@Component
class CaseValidator {

    private static final int SUSPECT_COUNT = 4;
    private static final Pattern DIGITS = Pattern.compile("[0-9]+");
    private static final Set<String> TYPES = Set.of(
            "normal", "fire", "water", "electric", "grass", "ice", "fighting", "poison", "ground",
            "flying", "psychic", "bug", "rock", "ghost", "dragon", "dark", "steel", "fairy");
    private static final Set<String> SHAPES = Set.of(
            "ball", "squiggle", "fish", "arms", "blob", "upright", "legs", "quadruped", "wings",
            "tentacles", "heads", "humanoid", "bug-wings", "armor");
    private static final Set<String> COLORS = Set.of(
            "black", "blue", "brown", "gray", "green", "pink", "purple", "red", "white", "yellow");

    private final JudgeRegistry judges;

    CaseValidator(JudgeRegistry judges) {
        this.judges = judges;
    }

    List<ValidationViolation> validate(CaseDefinition definition) {
        List<ValidationViolation> violations = checkIntegrity(definition);
        return violations.isEmpty() ? checkLogic(definition) : violations;
    }

    private List<ValidationViolation> checkIntegrity(CaseDefinition definition) {
        List<ValidationViolation> found = new ArrayList<>();
        if (definition.suspects().size() != SUSPECT_COUNT) {
            add(found, "A1", "용의자 수", "용의자 " + definition.suspects().size() + "명");
        }
        if (definition.suspects().stream().noneMatch(s -> s.pokemonId() == definition.answerPokemonId())) {
            add(found, "A2", "정답 포함", "pokemonId=" + definition.answerPokemonId());
        }

        Set<Long> clueIds = definition.clues().stream().map(ClueDefinition::clueId).collect(Collectors.toSet());
        Map<Long, List<Long>> required = new HashMap<>();
        for (Prerequisite p : definition.prerequisites()) {
            String pair = "clueId=" + p.clueId() + ", requiredClueId=" + p.requiredClueId();
            if (!clueIds.contains(p.clueId()) || !clueIds.contains(p.requiredClueId())) {
                add(found, "A3", "선행 조건의 사건", pair);
            } else if (p.clueId() == p.requiredClueId()) {
                add(found, "A4", "선행 조건 자기 참조", pair);
            } else {
                required.computeIfAbsent(p.clueId(), id -> new ArrayList<>()).add(p.requiredClueId());
            }
        }
        Set<Long> done = new HashSet<>();
        for (Long clueId : required.keySet()) {
            if (hasCycle(clueId, required, new HashSet<>(), done)) {
                add(found, "A5", "선행 조건 순환", "clueId=" + clueId);
                break;
            }
        }

        for (ClueDefinition clue : definition.clues()) {
            checkClue(definition, clue, found);
        }
        return found;
    }

    private void checkClue(CaseDefinition definition, ClueDefinition clue, List<ValidationViolation> found) {
        String id = "clueId=" + clue.clueId();
        long coordinates = Stream.of(clue.areaX(), clue.areaY(), clue.areaW(), clue.areaH())
                .filter(Objects::nonNull)
                .count();
        boolean hasPrerequisite = definition.prerequisites().stream().anyMatch(p -> p.clueId() == clue.clueId());
        if (clue.kind() == ClueKind.SCENE) {
            if (coordinates != 4) {
                add(found, "A6", "현장 단서 좌표", id);
            }
            if (hasPrerequisite) {
                add(found, "A10", "현장 단서의 선행 조건", id);
            }
        } else {
            if (coordinates != 0) {
                add(found, "A7", "추론 단서 좌표", id);
            }
            if (!hasPrerequisite) {
                add(found, "A9", "추론 단서의 선행 조건", id);
            }
        }
        if (clue.hasRule() && !isValidRule(definition, clue)) {
            add(found, "A8", "규칙 값", id + ", " + clue.conditionType() + "=[" + clue.conditionValue() + "]");
        }
        if (exceedsImage(clue.areaX(), clue.areaW()) || exceedsImage(clue.areaY(), clue.areaH())) {
            add(found, "A11", "클릭 영역", id);
        }
    }

    private static boolean isValidRule(CaseDefinition definition, ClueDefinition clue) {
        String value = clue.conditionValue();
        if (value == null) {
            return false;
        }
        return switch (clue.conditionType()) {
            case HAS_TYPE, NOT_TYPE -> TYPES.contains(value);
            case MAX_HEIGHT, MAX_WEIGHT -> isPositiveInt(value);
            case SHAPE_IS -> SHAPES.contains(value);
            case COLOR_IS -> COLORS.contains(value);
            case NOT_TRAIT -> definition.judgmentTraitCodes().contains(value);
        };
    }

    private static boolean isPositiveInt(String value) {
        if (!DIGITS.matcher(value).matches()) {
            return false;
        }
        BigDecimal number = new BigDecimal(value);
        return number.signum() > 0 && number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) <= 0;
    }

    private static boolean exceedsImage(BigDecimal start, BigDecimal length) {
        return start != null && length != null && start.add(length).compareTo(BigDecimal.ONE) > 0;
    }

    private static boolean hasCycle(Long clueId, Map<Long, List<Long>> required, Set<Long> path, Set<Long> done) {
        if (done.contains(clueId)) {
            return false;
        }
        if (!path.add(clueId)) {
            return true;
        }
        for (Long next : required.getOrDefault(clueId, List.of())) {
            if (hasCycle(next, required, path, done)) {
                return true;
            }
        }
        path.remove(clueId);
        done.add(clueId);
        return false;
    }

    private List<ValidationViolation> checkLogic(CaseDefinition definition) {
        List<ValidationViolation> found = new ArrayList<>();
        int answer = definition.answerPokemonId();
        List<ClueDefinition> ruled = definition.clues().stream().filter(ClueDefinition::hasRule).toList();

        List<Integer> remaining = remaining(definition, ruled);
        if (!remaining.equals(List.of(answer))) {
            add(found, "B1", "정답 유일성", "남은 용의자=" + remaining + ", 기대=[" + answer + "]");
        }
        List<Suspect> wrong = definition.suspects().stream().filter(s -> s.pokemonId() != answer).toList();
        for (ClueDefinition clue : ruled) {
            if (wrong.stream().allMatch(s -> excludes(clue, s))) {
                add(found, "B2", "단일 단서 결정", "clueId=" + clue.clueId());
            }
        }
        for (Suspect suspect : wrong) {
            if (ruled.stream().noneMatch(clue -> excludes(clue, suspect))) {
                add(found, "B3", "배제 근거 없음", "pokemonId=" + suspect.pokemonId());
            }
        }
        Suspect culprit = definition.suspects().stream()
                .filter(s -> s.pokemonId() == answer)
                .findFirst()
                .orElseThrow();
        for (ClueDefinition clue : ruled) {
            if (excludes(clue, culprit)) {
                add(found, "B4", "정답 무결성", "clueId=" + clue.clueId());
            }
        }
        for (ClueDefinition clue : definition.clues()) {
            if (clue.core() && !clue.hasRule()) {
                add(found, "B5", "미끼·보조 일관성", "clueId=" + clue.clueId());
            }
        }
        List<ClueDefinition> cores = definition.clues().stream().filter(ClueDefinition::core).toList();
        if (cores.isEmpty()) {
            add(found, "B6", "핵심 추리 필수성", "핵심 단서 없음");
        }
        for (ClueDefinition core : cores) {
            Set<Long> removed = withDependents(core.clueId(), definition.prerequisites());
            List<ClueDefinition> rest = ruled.stream().filter(c -> !removed.contains(c.clueId())).toList();
            if (remaining(definition, rest).size() < 2) {
                add(found, "B6", "핵심 추리 필수성", "clueId=" + core.clueId() + " 없이도 결정됨");
            }
        }
        return found;
    }

    /** 이 단서들의 규칙을 모두 적용했을 때 남는 용의자의 pokemonId */
    private List<Integer> remaining(CaseDefinition definition, List<ClueDefinition> ruled) {
        return definition.suspects().stream()
                .filter(suspect -> ruled.stream().noneMatch(clue -> excludes(clue, suspect)))
                .map(Suspect::pokemonId)
                .toList();
    }

    private boolean excludes(ClueDefinition clue, Suspect suspect) {
        return judges.excludes(clue.conditionType(), clue.conditionValue(), suspect.profile());
    }

    /** 단서와, 그 단서에 직접·간접으로 의존하는 추론 */
    private static Set<Long> withDependents(long clueId, List<Prerequisite> prerequisites) {
        Set<Long> removed = new HashSet<>(Set.of(clueId));
        boolean grew = true;
        while (grew) {
            grew = false;
            for (Prerequisite p : prerequisites) {
                if (removed.contains(p.requiredClueId()) && removed.add(p.clueId())) {
                    grew = true;
                }
            }
        }
        return removed;
    }

    private static void add(List<ValidationViolation> found, String code, String name, String detail) {
        found.add(new ValidationViolation(code, name, detail));
    }
}
