package com.metamong.memorytrace.judge;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.cases.entity.CaseSuspect;
import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.EvidenceRule;
import com.metamong.memorytrace.cases.repository.CaseFileRepository;
import com.metamong.memorytrace.cases.repository.CaseSuspectRepository;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import com.metamong.memorytrace.pokemon.repository.PokemonTraitRepository;
import com.metamong.memorytrace.pokemon.service.PokemonProfileMapper;
import com.metamong.memorytrace.testdb.IntegrationTestSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * 샘플 SQL(02_sample.sql)을 넣은 테스트 DB의 사건 데이터에 판정기를 적용한다. 읽기만 한다.
 * 데이터를 Java에 복사하지 않아 SQL이 바뀌면 바로 드러난다. 기대값은 docs/backend_design.md 6.9의 표다.
 */
@Transactional(readOnly = true)
class JudgeSampleDataIntegrationTest extends IntegrationTestSupport {

    /** 사건 → (규칙이 있는 단서 코드 → 배제되는 포켓몬 이름) */
    private static final Map<Long, Map<String, Set<String>>> EXPECTED = Map.of(
            1L, Map.of(
                    "E2", Set.of("고우스트", "무우마"),
                    "I1", Set.of("고우스트", "윤겔라")),
            2L, Map.of(
                    "I1", Set.of("꼬부기", "코일"),
                    "I2", Set.of("파이리")),
            3L, Map.of(
                    "E1", Set.of("깨비참"),
                    "E5", Set.of("니드런♀"),
                    "I1", Set.of("지그제구리")));
    private static final Map<Long, String> ANSWERS = Map.of(1L, "고라파덕", 2L, "브케인", 3L, "이브이");

    @Autowired
    private JudgeRegistry registry;
    @Autowired
    private CaseFileRepository cases;
    @Autowired
    private CaseSuspectRepository caseSuspects;
    @Autowired
    private ClueRepository clues;
    @Autowired
    private PokemonTraitRepository traits;

    @ParameterizedTest(name = "CASE {0}: 단서별 배제되는 용의자와 남는 용의자")
    @ValueSource(longs = {1L, 2L, 3L})
    void eachRuleExcludesExactlyTheExpectedSuspects(long caseId) {
        List<Pokemon> suspects = suspectsOf(caseId);
        Map<String, EvidenceRule> rules = rulesOf(caseId);
        List<String> names = suspects.stream().map(Pokemon::getNameKo).toList();
        assertThat(names).hasSize(4);
        // 표에 없는 단서에 규칙이 생기거나 규칙이 빠지면 실패한다
        assertThat(rules.keySet()).containsExactlyInAnyOrderElementsOf(EXPECTED.get(caseId).keySet());

        rules.forEach((clueCode, rule) -> {
            Set<String> expected = EXPECTED.get(caseId).get(clueCode);
            Map<Boolean, List<String>> judged = suspects.stream().collect(Collectors.partitioningBy(
                    pokemon -> excludes(rule, pokemon),
                    Collectors.mapping(Pokemon::getNameKo, Collectors.toList())));

            assertThat(judged.get(true)).as("%s에 배제되는 용의자", clueCode)
                    .containsExactlyInAnyOrderElementsOf(expected);
            assertThat(judged.get(false)).as("%s에 배제되지 않는 용의자", clueCode)
                    .containsExactlyInAnyOrderElementsOf(
                            names.stream().filter(name -> !expected.contains(name)).toList());
        });
    }

    @ParameterizedTest(name = "CASE {0}: 정답은 배제되지 않고, 모든 규칙을 적용하면 정답만 남는다")
    @ValueSource(longs = {1L, 2L, 3L})
    void onlyTheAnswerSurvivesEveryRule(long caseId) {
        CaseFile caseFile = cases.findById(caseId).orElseThrow();
        Pokemon answer = caseFile.getAnswerPokemon();
        assertThat(answer.getNameKo()).isEqualTo(ANSWERS.get(caseId));
        Map<String, EvidenceRule> rules = rulesOf(caseId);
        assertThat(rules).isNotEmpty();

        assertThat(rules.values()).noneMatch(rule -> excludes(rule, answer));
        assertThat(suspectsOf(caseId))
                .filteredOn(pokemon -> rules.values().stream().noneMatch(rule -> excludes(rule, pokemon)))
                .extracting(Pokemon::getId)
                .containsExactly(answer.getId());
    }

    @Test
    @DisplayName("샘플의 규칙으로 판정 조건 7종이 모두 쓰인다")
    void sampleRulesUseEveryConditionType() {
        assertThat(EXPECTED.keySet().stream()
                .flatMap(caseId -> rulesOf(caseId).values().stream())
                .map(EvidenceRule::getConditionType)
                .distinct())
                .containsExactlyInAnyOrder(ConditionType.values());
    }

    private boolean excludes(EvidenceRule rule, Pokemon pokemon) {
        return registry.excludes(rule.getConditionType(), rule.getConditionValue(),
                PokemonProfileMapper.toProfile(pokemon, traits.findAll()));
    }

    private List<Pokemon> suspectsOf(long caseId) {
        return caseSuspects.findByCaseFileIdOrderByDisplayOrderAscIdAsc(caseId).stream()
                .map(CaseSuspect::getPokemon)
                .toList();
    }

    private Map<String, EvidenceRule> rulesOf(long caseId) {
        Map<String, EvidenceRule> rules = new LinkedHashMap<>();
        for (Clue clue : clues.findByCaseIdWithRule(caseId)) {
            if (clue.getRule() != null) {
                rules.put(clue.getClueCode(), clue.getRule());
            }
        }
        return rules;
    }
}
