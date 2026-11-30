package com.metamong.memorytrace.judge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 판정기 7종 (docs/backend_design.md 9.1). */
class ExclusionJudgeTest {

    private final JudgeRegistry registry = JudgeRegistry.standard();

    @ParameterizedTest(name = "타입 {0}/{1}, HAS_TYPE fire → {2}")
    @CsvSource(nullValues = "-", value = {
            "fire,  -,     false",
            "fire,  steel, false",
            "water, fire,  false",
            "water, steel, true",
            "water, -,     true"})
    void hasType(String type1, String type2, boolean excluded) {
        assertThat(registry.excludes(ConditionType.HAS_TYPE, "fire", typed(type1, type2))).isEqualTo(excluded);
    }

    @ParameterizedTest(name = "타입 {0}/{1}, NOT_TYPE ghost → {2}")
    @CsvSource(nullValues = "-", value = {
            "ghost,  -,      true",
            "ghost,  poison, true",
            "poison, ghost,  true",
            "water,  steel,  false",
            "water,  -,      false"})
    void notType(String type1, String type2, boolean excluded) {
        assertThat(registry.excludes(ConditionType.NOT_TYPE, "ghost", typed(type1, type2))).isEqualTo(excluded);
    }

    @ParameterizedTest(name = "키 {0}dm, 상한 10 → {1}")
    @CsvSource({"9, false", "10, false", "11, true"})
    void maxHeight(int heightDm, boolean excluded) {
        // 몸무게는 상한을 크게 넘겨, 키만 보는지 확인한다
        PokemonProfile profile = sized(heightDm, 9999);

        assertThat(registry.excludes(ConditionType.MAX_HEIGHT, "10", profile)).isEqualTo(excluded);
    }

    @ParameterizedTest(name = "몸무게 {0}hg, 상한 100 → {1}")
    @CsvSource({"99, false", "100, false", "101, true"})
    void maxWeight(int weightHg, boolean excluded) {
        PokemonProfile profile = sized(9999, weightHg);

        assertThat(registry.excludes(ConditionType.MAX_WEIGHT, "100", profile)).isEqualTo(excluded);
    }

    @Test
    @DisplayName("SHAPE_IS·COLOR_IS: 같으면 배제하지 않고 다르면 배제한다")
    void shapeAndColor() {
        PokemonProfile profile = new PokemonProfile(Set.of("normal"), 3, 65, "quadruped", "brown", Set.of());

        assertThat(registry.excludes(ConditionType.SHAPE_IS, "quadruped", profile)).isFalse();
        assertThat(registry.excludes(ConditionType.SHAPE_IS, "wings", profile)).isTrue();
        assertThat(registry.excludes(ConditionType.COLOR_IS, "brown", profile)).isFalse();
        assertThat(registry.excludes(ConditionType.COLOR_IS, "blue", profile)).isTrue();
    }

    @Test
    @DisplayName("NOT_TRAIT: 가지면 배제, 다른 특징뿐이거나 특징이 없으면 배제하지 않는다")
    void notTrait() {
        assertThat(registry.excludes(ConditionType.NOT_TRAIT, "TAIL", withTraits("TAIL", "OTHER"))).isTrue();
        assertThat(registry.excludes(ConditionType.NOT_TRAIT, "TAIL", withTraits("OTHER"))).isFalse();
        assertThat(registry.excludes(ConditionType.NOT_TRAIT, "TAIL", withTraits())).isFalse();
    }

    @ParameterizedTest(name = "숫자 조건 값 [{0}]은 예외")
    @NullSource
    @ValueSource(strings = {"", " ", "abc", "10.5", " 10", "10 ", "+10", "-5", "0", "00", "2147483648", "１０"})
    void invalidNumberIsRejected(String value) {
        for (ConditionType type : new ConditionType[] {ConditionType.MAX_HEIGHT, ConditionType.MAX_WEIGHT}) {
            assertThatThrownBy(() -> registry.excludes(type, value, sized(5, 50)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining(type.name())
                    .hasMessageContaining("[" + value + "]");
        }
    }

    @Test
    @DisplayName("문자열 조건 값이 null이면 조용히 판정하지 않고 예외")
    void missingTextValueIsRejected() {
        for (ConditionType type : new ConditionType[] {ConditionType.HAS_TYPE, ConditionType.NOT_TYPE,
                ConditionType.SHAPE_IS, ConditionType.COLOR_IS, ConditionType.NOT_TRAIT}) {
            assertThatThrownBy(() -> registry.excludes(type, null, sized(5, 50)))
                    .isInstanceOf(NullPointerException.class);
        }
    }

    @Test
    @DisplayName("판정용 정보는 만든 뒤에 바꿀 수 없다")
    void profileIsImmutable() {
        PokemonProfile profile = typed("water", null);

        assertThatThrownBy(() -> profile.types().add("fire")).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> profile.traitCodes().add("X"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static PokemonProfile typed(String type1, String type2) {
        Set<String> types = type2 == null ? Set.of(type1) : Set.of(type1, type2);
        return new PokemonProfile(types, 5, 50, "upright", "blue", Set.of());
    }

    private static PokemonProfile sized(int heightDm, int weightHg) {
        return new PokemonProfile(Set.of("normal"), heightDm, weightHg, "upright", "blue", Set.of());
    }

    private static PokemonProfile withTraits(String... codes) {
        return new PokemonProfile(Set.of("fire"), 5, 50, "upright", "red", Set.of(codes));
    }
}
