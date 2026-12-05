package com.metamong.memorytrace.cases.validation;

import com.metamong.memorytrace.cases.entity.ClueKind;
import com.metamong.memorytrace.judge.ConditionType;
import com.metamong.memorytrace.judge.PokemonProfile;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

/**
 * 검증에 필요한 사건 데이터. DB와 분리해 검사기를 단위 테스트할 수 있게 한다.
 *
 * @param prerequisites      어느 한쪽이라도 이 사건의 단서인 선행 조건 전부
 * @param judgmentTraitCodes pokemon_trait에서 is_judgment = TRUE인 trait_code
 */
record CaseDefinition(long caseId, String caseCode, boolean enabled, int answerPokemonId,
                      List<Suspect> suspects, List<ClueDefinition> clues,
                      List<Prerequisite> prerequisites, Set<String> judgmentTraitCodes) {

    record Suspect(int pokemonId, PokemonProfile profile) {
    }

    /** 규칙이 없는 단서는 conditionType과 conditionValue가 null */
    record ClueDefinition(long clueId, String clueCode, ClueKind kind, ConditionType conditionType,
                          String conditionValue, boolean core,
                          BigDecimal areaX, BigDecimal areaY, BigDecimal areaW, BigDecimal areaH) {

        boolean hasRule() {
            return conditionType != null;
        }
    }

    record Prerequisite(long clueId, long requiredClueId) {
    }
}
