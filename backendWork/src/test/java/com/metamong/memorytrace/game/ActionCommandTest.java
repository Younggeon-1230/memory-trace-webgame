package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.metamong.memorytrace.game.entity.ActionType;
import com.metamong.memorytrace.game.service.ActionCommand;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 행동 종류와 대상의 조합 (docs/backend_design.md 6.6의 비교 표). DB 없이 실행한다. */
class ActionCommandTest {

    private static final String REQUEST_ID = "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b";

    @Test
    void factoriesFillOnlyTheirTargets() {
        assertThat(ActionCommand.investigate(1L, 2L, REQUEST_ID, 20L))
                .isEqualTo(new ActionCommand(1L, 2L, REQUEST_ID, ActionType.INVESTIGATE, 20L, null));
        assertThat(ActionCommand.exclude(1L, 2L, REQUEST_ID, 20L, 9L))
                .isEqualTo(new ActionCommand(1L, 2L, REQUEST_ID, ActionType.EXCLUDE, 20L, 9L));
        assertThat(ActionCommand.accuse(1L, 2L, REQUEST_ID, 9L))
                .isEqualTo(new ActionCommand(1L, 2L, REQUEST_ID, ActionType.ACCUSE, null, 9L));
    }

    @ParameterizedTest(name = "{0}, clueId={1}, caseSuspectId={2}")
    @CsvSource(nullValues = "null", value = {
            "INVESTIGATE, null, null",
            "INVESTIGATE, 20,   9",
            "INVESTIGATE, null, 9",
            "EXCLUDE,     null, 9",
            "EXCLUDE,     20,   null",
            "EXCLUDE,     null, null",
            "ACCUSE,      20,   9",
            "ACCUSE,      20,   null",
            "ACCUSE,      null, null",
            "INFER,       20,   null",
            "INFER,       null, null",
            "INFER,       20,   9",
            "INFER,       null, 9",
    })
    void rejectsWrongTargets(ActionType type, Long clueId, Long caseSuspectId) {
        assertThatThrownBy(() -> new ActionCommand(1L, 2L, REQUEST_ID, type, clueId, caseSuspectId))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requiresIdentifiers() {
        assertThatThrownBy(() -> ActionCommand.investigate(null, 2L, REQUEST_ID, 20L))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ActionCommand.investigate(1L, null, REQUEST_ID, 20L))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ActionCommand.investigate(1L, 2L, null, 20L))
                .isInstanceOf(NullPointerException.class);
    }
}
