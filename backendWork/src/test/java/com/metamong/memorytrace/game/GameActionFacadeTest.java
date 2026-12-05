package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.metamong.memorytrace.common.error.InvalidRequestException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import com.metamong.memorytrace.game.service.AccusationService;
import com.metamong.memorytrace.game.service.ActionCommand;
import com.metamong.memorytrace.game.service.ActionOutcome;
import com.metamong.memorytrace.game.service.ActionReplayService;
import com.metamong.memorytrace.game.service.ExclusionService;
import com.metamong.memorytrace.game.service.GameActionFacade;
import com.metamong.memorytrace.game.service.InvestigationService;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** 처리한 응답은 그대로, 이미 처리한 요청과 insert 충돌만 재생 (docs/backend_design.md 6.1, 6.8). DB 없이 실행한다. */
class GameActionFacadeTest {

    private static final String REQUEST_ID = "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b";

    private final InvestigationService investigationService = mock(InvestigationService.class);
    private final ActionReplayService replayService = mock(ActionReplayService.class);
    private final GameActionFacade facade = new GameActionFacade(
            investigationService, mock(ExclusionService.class), mock(AccusationService.class), replayService);
    private final InvestigationRequest request = new InvestigationRequest(REQUEST_ID, 20L);
    private final ActionCommand command = ActionCommand.investigate(1L, 2L, REQUEST_ID, 20L);

    @Test
    void completedResponseIsReturnedWithoutReplay() {
        ActionResponse response = ActionResponse.rejected("거절", null);
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.Completed(response));

        assertThat(facade.investigate(1L, 2L, request)).isSameAs(response);
        verifyNoInteractions(replayService);
    }

    @Test
    void alreadyProcessedIsReplayedWithTheSameCommand() {
        ActionResponse replayed = ActionResponse.rejected("재생", null);
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.AlreadyProcessed());
        when(replayService.replay(command)).thenReturn(replayed);

        assertThat(facade.investigate(1L, 2L, request)).isSameAs(replayed);
    }

    @Test
    @DisplayName("T20: insert 충돌 뒤 같은 requestId의 기록이 있으면 재생한다")
    void conflictWithARecordedRequestIsReplayed() {
        ActionResponse replayed = ActionResponse.rejected("재생", null);
        when(investigationService.investigate(command)).thenThrow(new DataIntegrityViolationException("충돌"));
        when(replayService.replayIfRecorded(command)).thenReturn(Optional.of(replayed));

        assertThat(facade.investigate(1L, 2L, request)).isSameAs(replayed);
    }

    @Test
    @DisplayName("T20: 재조회에 기록이 없으면 원래 예외 객체를 그대로 던진다")
    void conflictWithoutARecordRethrowsTheOriginalException() {
        DataIntegrityViolationException original = new DataIntegrityViolationException("다른 제약 위반");
        when(investigationService.investigate(command)).thenThrow(original);
        when(replayService.replayIfRecorded(command)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.investigate(1L, 2L, request)).isSameAs(original);
        verify(replayService, never()).replay(any());
    }

    @Test
    @DisplayName("T20: 재조회한 기록이 이번 요청과 다르면 재생의 400이 그대로 나간다")
    void conflictWithAnotherRequestKeepsTheReplayError() {
        InvalidRequestException reused = new InvalidRequestException("이미 사용된 requestId입니다.");
        when(investigationService.investigate(command)).thenThrow(new DataIntegrityViolationException("충돌"));
        when(replayService.replayIfRecorded(command)).thenThrow(reused);

        assertThatThrownBy(() -> facade.investigate(1L, 2L, request)).isSameAs(reused);
    }

    @Test
    @DisplayName("무결성 예외가 아닌 오류는 재조회하지 않는다")
    void otherFailuresAreNotReplayed() {
        IllegalStateException failure = new IllegalStateException("다른 오류");
        when(investigationService.investigate(command)).thenThrow(failure);

        assertThatThrownBy(() -> facade.investigate(1L, 2L, request)).isSameAs(failure);
        verifyNoInteractions(replayService);
    }
}
