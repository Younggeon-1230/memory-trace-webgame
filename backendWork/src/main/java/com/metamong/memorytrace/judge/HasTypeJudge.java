package com.metamong.memorytrace.judge;

/** 범인에게 있어야 하는 타입. 어느 타입도 그 값이 아니면 배제한다. */
public final class HasTypeJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.HAS_TYPE;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return !profile.types().contains(ConditionValues.text(conditionValue));
    }
}
