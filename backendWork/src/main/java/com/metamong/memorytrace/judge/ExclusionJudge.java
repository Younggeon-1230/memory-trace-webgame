package com.metamong.memorytrace.judge;

/** 조건 유형 하나의 판정 (docs/backend_design.md 6.9). 상태가 없으며 입력만으로 결과가 정해진다. */
public interface ExclusionJudge {

    /** 이 판정기가 담당하는 조건 유형 */
    ConditionType conditionType();

    /**
     * @param profile        용의자의 판정용 정보
     * @param conditionValue evidence_rule.condition_value
     * @return 용의자가 조건에 맞지 않아 <b>배제할 수 있으면</b> true
     * @throws IllegalArgumentException 숫자여야 하는 조건 값이 1 이상의 정수가 아닐 때
     */
    boolean excludes(PokemonProfile profile, String conditionValue);
}
