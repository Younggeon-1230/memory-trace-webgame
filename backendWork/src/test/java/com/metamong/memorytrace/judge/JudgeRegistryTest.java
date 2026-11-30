package com.metamong.memorytrace.judge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.metamong.memorytrace.common.config.JudgeConfig;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class JudgeRegistryTest {

    private static final List<ExclusionJudge> ALL = List.of(new HasTypeJudge(), new NotTypeJudge(),
            new MaxHeightJudge(), new MaxWeightJudge(), new ShapeIsJudge(), new ColorIsJudge(),
            new NotTraitJudge());

    @Test
    @DisplayName("판정기 7종은 서로 다른 조건 유형을 하나씩 담당한다")
    void sevenJudgesCoverEveryType() {
        assertThat(ALL).extracting(ExclusionJudge::conditionType)
                .containsExactlyInAnyOrder(ConditionType.values());
        assertThat(new JudgeRegistry(ALL)).isNotNull();
    }

    @Test
    @DisplayName("standard()는 모든 조건 유형을 판정할 수 있다")
    void standardRegistryJudgesEveryType() {
        PokemonProfile profile = new PokemonProfile(Set.of("normal"), 3, 20, "wings", "brown", Set.of());
        JudgeRegistry registry = JudgeRegistry.standard();

        Arrays.stream(ConditionType.values()).forEach(type -> registry.excludes(type, "1", profile));
    }

    @Test
    @DisplayName("어느 하나가 빠져도 만들 수 없고, 빠진 유형을 알려 준다")
    void missingJudgeFails() {
        for (ExclusionJudge removed : ALL) {
            List<ExclusionJudge> rest = ALL.stream().filter(judge -> judge != removed).toList();

            assertThatThrownBy(() -> new JudgeRegistry(rest))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("판정기가 없는")
                    .hasMessageContaining(removed.conditionType().name());
        }
    }

    @Test
    @DisplayName("같은 유형이 두 번 등록되면 만들 수 없다")
    void duplicateJudgeFails() {
        List<ExclusionJudge> duplicated = new ArrayList<>(ALL);
        duplicated.add(new ColorIsJudge());

        assertThatThrownBy(() -> new JudgeRegistry(duplicated))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("중복")
                .hasMessageContaining("COLOR_IS");
    }

    @Test
    @DisplayName("설정은 레지스트리 빈 하나를 만들고, 레지스트리를 만들지 못하면 컨텍스트가 시작되지 않는다")
    void invalidRegistryStopsStartup() {
        new ApplicationContextRunner().withUserConfiguration(JudgeConfig.class)
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(JudgeRegistry.class));

        new ApplicationContextRunner()
                .withBean(JudgeRegistry.class, () -> new JudgeRegistry(ALL.subList(0, 6)))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("판정기가 없는 조건 유형");
                });
    }
}
