package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import com.metamong.memorytrace.game.service.ActionCommand;
import com.metamong.memorytrace.game.service.ActionOutcome;
import com.metamong.memorytrace.game.service.ActionReplayService;
import com.metamong.memorytrace.game.service.GameActionFacade;
import com.metamong.memorytrace.game.service.InvestigationService;
import org.junit.jupiter.api.Test;

/** 처리한 응답은 그대로, 이미 처리한 요청만 재생 (docs/backend_design.md 6.1). DB 없이 실행한다. */
class GameActionFacadeTest {

    private static final String REQUEST_ID = "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b";

    private final InvestigationService investigationService = mock(InvestigationService.class);
    private final ActionReplayService replayService = mock(ActionReplayService.class);
    private final GameActionFacade facade = new GameActionFacade(investigationService, replayService);
    private final InvestigationRequest request = new InvestigationRequest(REQUEST_ID, 20L);
    private final ActionCommand command = ActionCommand.investigate(1L, 2L, REQUEST_ID, 20L);

    @Test
    void completedResponseIsReturnedWithoutReplay() {
        ActionResponse response = ActionResponse.rejected("거절", null);
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.Completed(response));

        assertThat(facade.investigate(1L, 2L, request)).isSameAs(response);
        verify(replayService, never()).replay(any());
    }

    @Test
    void alreadyProcessedIsReplayedWithTheSameCommand() {
        ActionResponse replayed = ActionResponse.rejected("재생", null);
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.AlreadyProcessed());
        when(replayService.replay(command)).thenReturn(replayed);

        assertThat(facade.investigate(1L, 2L, request)).isSameAs(replayed);
    }
}
