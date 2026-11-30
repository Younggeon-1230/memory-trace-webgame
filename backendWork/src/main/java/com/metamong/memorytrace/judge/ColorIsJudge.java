package com.metamong.memorytrace.judge;

/** 범인의 도감 대표 색. 색이 다르면 배제한다. */
public final class ColorIsJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.COLOR_IS;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return !profile.color().equals(ConditionValues.text(conditionValue));
    }
}
