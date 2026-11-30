package com.metamong.memorytrace.pokemon;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.metamong.memorytrace.judge.PokemonProfile;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import com.metamong.memorytrace.pokemon.entity.PokemonTrait;
import com.metamong.memorytrace.pokemon.service.PokemonProfileMapper;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class PokemonProfileMapperTest {

    @Test
    @DisplayName("정수 dm·hg를 그대로 담고, type2가 NULL이면 타입은 하나다")
    void singleType() {
        Pokemon pokemon = pokemon(54, "water", null);

        PokemonProfile profile = PokemonProfileMapper.toProfile(pokemon, List.of());

        assertThat(profile.types()).containsExactly("water");
        assertThat(profile.heightDm()).isEqualTo(8);
        assertThat(profile.weightHg()).isEqualTo(196);
        assertThat(profile.shape()).isEqualTo("upright");
        assertThat(profile.color()).isEqualTo("yellow");
        assertThat(profile.traitCodes()).isEmpty();
    }

    @Test
    @DisplayName("타입 두 개를 모두 담는다")
    void twoTypes() {
        Pokemon pokemon = pokemon(93, "ghost", "poison");

        assertThat(PokemonProfileMapper.toProfile(pokemon, List.of()).types())
                .containsExactlyInAnyOrder("ghost", "poison");
    }

    /** 특징의 is_judgment는 보지 않는다. 다른 포켓몬의 특징은 담지 않는다. */
    @Test
    @DisplayName("화면에 보이지 않는 특징까지 그 포켓몬의 것을 전부 담는다")
    void everyTraitOfThePokemon() {
        Pokemon pokemon = pokemon(54, "water", null);
        Pokemon other = pokemon(4, "fire", null);
        PokemonTrait shown = trait(pokemon, "SHOWN", true);
        PokemonTrait hidden = trait(pokemon, "HIDDEN", false);
        PokemonTrait others = trait(other, "OTHERS", true);

        assertThat(PokemonProfileMapper.toProfile(pokemon, List.of(shown, hidden, others)).traitCodes())
                .containsExactlyInAnyOrder("SHOWN", "HIDDEN");
    }

    private static Pokemon pokemon(int id, String type1, String type2) {
        Pokemon pokemon = mock(Pokemon.class);
        when(pokemon.getId()).thenReturn(id);
        when(pokemon.getType1()).thenReturn(type1);
        when(pokemon.getType2()).thenReturn(type2);
        when(pokemon.getHeightDm()).thenReturn(8);
        when(pokemon.getWeightHg()).thenReturn(196);
        when(pokemon.getShape()).thenReturn("upright");
        when(pokemon.getColor()).thenReturn("yellow");
        return pokemon;
    }

    private static PokemonTrait trait(Pokemon owner, String code, boolean judgment) {
        PokemonTrait trait = mock(PokemonTrait.class);
        when(trait.getPokemon()).thenReturn(owner);
        when(trait.getTraitCode()).thenReturn(code);
        when(trait.isJudgment()).thenReturn(judgment);
        return trait;
    }
}
