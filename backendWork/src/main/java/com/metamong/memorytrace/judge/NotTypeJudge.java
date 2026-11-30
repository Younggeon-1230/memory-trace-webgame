package com.metamong.memorytrace.judge;

/** 범인에게 없어야 하는 타입. 타입 중 하나라도 그 값이면 배제한다. */
public final class NotTypeJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.NOT_TYPE;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return profile.types().contains(ConditionValues.text(conditionValue));
    }
}
