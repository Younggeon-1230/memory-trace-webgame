package com.metamong.memorytrace.judge;

/** 키의 상한(dm). 상한보다 크면 배제하고 같으면 배제하지 않는다. */
public final class MaxHeightJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.MAX_HEIGHT;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return profile.heightDm() > ConditionValues.positiveInteger(conditionType(), conditionValue);
    }
}
