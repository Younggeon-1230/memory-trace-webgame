package com.metamong.memorytrace.judge;

/** 범인의 체형. 체형이 다르면 배제한다. */
public final class ShapeIsJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.SHAPE_IS;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return !profile.shape().equals(ConditionValues.text(conditionValue));
    }
}
