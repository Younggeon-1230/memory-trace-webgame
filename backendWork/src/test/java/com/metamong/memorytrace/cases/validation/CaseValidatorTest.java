package com.metamong.memorytrace.cases.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.cases.validation.CaseDefinition.ClueDefinition;
import com.metamong.memorytrace.cases.validation.CaseDefinition.Prerequisite;
import com.metamong.memorytrace.cases.validation.CaseDefinition.Suspect;
import com.metamong.memorytrace.judge.ConditionType;
import com.metamong.memorytrace.judge.JudgeRegistry;
import com.metamong.memorytrace.judge.PokemonProfile;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 작은 사건을 하나씩 망가뜨려 해당 코드로 실패하는지 확인한다 (9.2). DB가 필요 없다. */
class CaseValidatorTest {

    private final CaseValidator validator = new CaseValidator(JudgeRegistry.standard());

    /** 정답은 1번. 단서 10은 2번, 단서 11은 3번, 추론 12는 4번을 배제한다. */
    private static final List<Suspect> SUSPECTS = List.of(
            suspect(1, 5, 50, "red"), suspect(2, 20, 50, "red"),
            suspect(3, 5, 500, "red"), suspect(4, 5, 50, "blue"));
    private static final ClueDefinition HEIGHT = scene(10, ConditionType.MAX_HEIGHT, "10", true);
    private static final ClueDefinition WEIGHT = scene(11, ConditionType.MAX_WEIGHT, "100", true);
    private static final ClueDefinition COLOR = inference(12, ConditionType.COLOR_IS, "red", true);
    private static final List<ClueDefinition> CLUES = List.of(HEIGHT, WEIGHT, COLOR);
    private static final List<Prerequisite> PREREQUISITES = List.of(new Prerequisite(12, 10));

    @Test
    @DisplayName("정상 사건은 위반이 없다")
    void validCasePasses() {
        assertThat(codes(1, SUSPECTS, CLUES, PREREQUISITES)).isEmpty();
    }

    @Test
    @DisplayName("A1~A11: 데이터가 잘못되면 해당 코드로 실패하고 B는 검사하지 않는다")
    void integrityViolations() {
        assertThat(codes(1, SUSPECTS.subList(0, 3), CLUES, PREREQUISITES)).containsExactly("A1");
        assertThat(codes(9, SUSPECTS, CLUES, PREREQUISITES)).containsExactly("A2");
        assertThat(codes(1, SUSPECTS, CLUES, plus(new Prerequisite(12, 99)))).containsExactly("A3");
        assertThat(codes(1, SUSPECTS, CLUES, plus(new Prerequisite(12, 12)))).containsExactly("A4");
        ClueDefinition other = inference(13, null, null, false);
        assertThat(codes(1, SUSPECTS, with(other),
                plus(new Prerequisite(13, 12), new Prerequisite(12, 13)))).containsExactly("A5");
        assertThat(codes(1, SUSPECTS, with(bare(13, ClueKind.SCENE, null)), PREREQUISITES))
                .containsExactly("A6");
        assertThat(codes(1, SUSPECTS, with(bare(13, ClueKind.INFERENCE, "0.1")),
                plus(new Prerequisite(13, 10)))).containsExactly("A7");
        for (ClueDefinition bad : List.of(scene(13, ConditionType.MAX_HEIGHT, "0", false),
                scene(13, ConditionType.HAS_TYPE, "wind", false),
                scene(13, ConditionType.NOT_TRAIT, "unknown", false))) {
            assertThat(codes(1, SUSPECTS, with(bad), PREREQUISITES)).containsExactly("A8");
        }
        assertThat(codes(1, SUSPECTS, with(other), PREREQUISITES)).containsExactly("A9");
        assertThat(codes(1, SUSPECTS, CLUES, plus(new Prerequisite(11, 10)))).containsExactly("A10");
        assertThat(codes(1, SUSPECTS, with(bare(13, ClueKind.SCENE, "0.6")), PREREQUISITES))
                .containsExactly("A11");
    }

    @Test
    @DisplayName("B1~B6: 사건 논리가 어긋나면 해당 코드로 실패한다")
    void logicViolations() {
        assertThat(codes(1, SUSPECTS, List.of(HEIGHT, WEIGHT), List.of())).contains("B1", "B3");

        List<Suspect> tagged = List.of(SUSPECTS.get(0), tagged(2), tagged(3), tagged(4));
        assertThat(codes(1, tagged, with(scene(13, ConditionType.NOT_TRAIT, "wrong", false)), PREREQUISITES))
                .contains("B2");
        assertThat(codes(1, SUSPECTS, with(scene(13, ConditionType.COLOR_IS, "blue", false)), PREREQUISITES))
                .contains("B4");
        assertThat(codes(1, SUSPECTS, with(scene(13, null, null, true)), PREREQUISITES)).contains("B5");
        // 같은 용의자를 배제하는 단서가 더 있으면 핵심 단서 11이 없어도 결정된다
        assertThat(codes(1, SUSPECTS, with(scene(13, ConditionType.MAX_WEIGHT, "100", false)), PREREQUISITES))
                .containsExactly("B6");
        assertThat(codes(1, SUSPECTS, List.of(
                scene(10, ConditionType.MAX_HEIGHT, "10", false), scene(11, ConditionType.MAX_WEIGHT, "100", false),
                scene(12, ConditionType.COLOR_IS, "red", false)), List.of())).containsExactly("B6");
    }

    private List<String> codes(int answer, List<Suspect> suspects, List<ClueDefinition> clues,
                               List<Prerequisite> prerequisites) {
        CaseDefinition definition = new CaseDefinition(1, "TEST", true, answer, suspects, clues,
                prerequisites, Set.of("wrong"));
        return validator.validate(definition).stream().map(ValidationViolation::code).distinct().toList();
    }

    private static List<ClueDefinition> with(ClueDefinition extra) {
        List<ClueDefinition> clues = new ArrayList<>(CLUES);
        clues.add(extra);
        return clues;
    }

    private static List<Prerequisite> plus(Prerequisite... extra) {
        List<Prerequisite> prerequisites = new ArrayList<>(PREREQUISITES);
        prerequisites.addAll(List.of(extra));
        return prerequisites;
    }

    private static Suspect suspect(int id, int height, int weight, String color) {
        return new Suspect(id, new PokemonProfile(Set.of("normal"), height, weight, "quadruped", color, Set.of()));
    }

    private static Suspect tagged(int id) {
        PokemonProfile p = SUSPECTS.get(id - 1).profile();
        return new Suspect(id, new PokemonProfile(p.types(), p.heightDm(), p.weightHg(), p.shape(), p.color(),
                Set.of("wrong")));
    }

    private static ClueDefinition scene(long id, ConditionType type, String value, boolean core) {
        BigDecimal v = new BigDecimal("0.1");
        return new ClueDefinition(id, "E" + id, ClueKind.SCENE, type, value, core, v, v, v, v);
    }

    private static ClueDefinition inference(long id, ConditionType type, String value, boolean core) {
        return new ClueDefinition(id, "I" + id, ClueKind.INFERENCE, type, value, core, null, null, null, null);
    }

    /** 규칙 없는 단서. 네 좌표에 같은 값을 넣어 좌표 위반을 만든다. */
    private static ClueDefinition bare(long id, ClueKind kind, String position) {
        BigDecimal v = position == null ? null : new BigDecimal(position);
        return new ClueDefinition(id, "X" + id, kind, null, null, false, v, v, v, v);
    }
}
