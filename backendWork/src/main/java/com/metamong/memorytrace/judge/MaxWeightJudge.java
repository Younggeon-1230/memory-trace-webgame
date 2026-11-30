package com.metamong.memorytrace.judge;

/** 몸무게의 상한(hg). 상한보다 무거우면 배제하고 같으면 배제하지 않는다. */
public final class MaxWeightJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.MAX_WEIGHT;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return profile.weightHg() > ConditionValues.positiveInteger(conditionType(), conditionValue);
    }
}
