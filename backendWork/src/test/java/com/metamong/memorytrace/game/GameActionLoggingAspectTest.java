package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.metamong.memorytrace.common.error.SessionEndedException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.InvestigationRequest;
import com.metamong.memorytrace.game.logging.GameActionLoggingAspect;
import com.metamong.memorytrace.game.service.AccusationService;
import com.metamong.memorytrace.game.service.ActionCommand;
import com.metamong.memorytrace.game.service.ActionOutcome;
import com.metamong.memorytrace.game.service.ActionReplayService;
import com.metamong.memorytrace.game.service.ExclusionService;
import com.metamong.memorytrace.game.service.GameActionFacade;
import com.metamong.memorytrace.game.service.InvestigationService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.dao.DataIntegrityViolationException;

/** 실제 Facade에 Aspect를 씌운다. 서비스만 가짜이며 DB 없이 실행한다 (docs/backend_design.md 6.12). */
class GameActionLoggingAspectTest {

    private static final String REQUEST_ID = "8f1c2a3b-4d5e-4f60-9a1b-2c3d4e5f6a7b";
    /** 로그에 나오면 안 되는 값. 응답 문구와 예외 문구에 넣어 확인한다. */
    private static final String SECRET = "정답은-이브이";

    private final InvestigationService investigationService = mock(InvestigationService.class);
    private final ActionReplayService replayTarget = mock(ActionReplayService.class);
    private final InvestigationRequest request = new InvestigationRequest(REQUEST_ID, 24L);
    private final ActionCommand command = ActionCommand.investigate(5L, 2L, REQUEST_ID, 24L);
    private final ActionResponse response = ActionResponse.investigated(SECRET, 24L, List.of(25L), null);

    private final Logger logger = (Logger) LoggerFactory.getLogger(GameActionLoggingAspect.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private GameActionFacade facade;

    @BeforeEach
    void wrapWithAspect() {
        GameActionLoggingAspect aspect = new GameActionLoggingAspect();
        ActionReplayService replayService = proxy(replayTarget, aspect);
        facade = proxy(new GameActionFacade(
            investigationService, mock(ExclusionService.class), mock(AccusationService.class), replayService), aspect);
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(logs);
    }

    @Test
    @DisplayName("반환값을 그대로 돌려주고 before → after → 요약을 남긴다. 응답 문구와 requestId 전체는 남기지 않는다")
    void completedAction() {
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.Completed(response));

        assertThat(facade.investigate(5L, 2L, request)).isSameAs(response);

        assertThat(AopUtils.isAopProxy(facade)).isTrue();
        assertThat(messages()).hasSize(3);
        assertThat(messages().get(0))
                .isEqualTo("[GAME][before] investigate user=5 session=2 INVESTIGATE clue=24 req=8f1c2a3b");
        assertThat(messages().get(1)).isEqualTo("[GAME][afterReturning] investigate session=2 -> SUCCESS +0 처리");
        assertThat(messages().get(2))
                .matches("\\[GAME]\\[around] session=2 user=5 INVESTIGATE clue=24 -> SUCCESS \\+0 처리 \\(\\d+ms\\)");
        assertThat(messages()).noneMatch(line -> line.contains(SECRET) || line.contains(REQUEST_ID));
    }

    @Test
    @DisplayName("재생은 재생으로 남기고, 다음 행동에는 표시가 남지 않는다")
    void replayIsMarkedOnlyForThatCall() {
        when(investigationService.investigate(command))
                .thenReturn(new ActionOutcome.AlreadyProcessed())
                .thenReturn(new ActionOutcome.Completed(response));
        when(replayTarget.replay(command)).thenReturn(response);

        assertThat(facade.investigate(5L, 2L, request)).isSameAs(response);
        assertThat(messages().get(1)).endsWith("-> SUCCESS +0 재생");
        assertThat(messages().get(2)).contains("-> SUCCESS +0 재생 (");

        logs.list.clear();
        facade.investigate(5L, 2L, request);

        assertThat(messages().get(1)).endsWith("-> SUCCESS +0 처리");
        assertThat(messages().get(2)).contains("-> SUCCESS +0 처리 (");
    }

    @Test
    @DisplayName("insert 충돌 뒤의 재생도 재생으로 남긴다")
    void replayAfterAConflict() {
        when(investigationService.investigate(command)).thenThrow(new DataIntegrityViolationException(SECRET));
        when(replayTarget.replayIfRecorded(command)).thenReturn(Optional.of(response));

        assertThat(facade.investigate(5L, 2L, request)).isSameAs(response);

        assertThat(messages().get(2)).contains("-> SUCCESS +0 재생 (");
        assertThat(messages()).noneMatch(line -> line.contains("[GAME][afterThrowing]"));
    }

    @Test
    @DisplayName("업무 오류는 같은 예외 객체를 다시 던지고 코드만 INFO로 남긴다")
    void apiExceptionPassesThrough() {
        SessionEndedException failure = new SessionEndedException();
        when(investigationService.investigate(command)).thenThrow(failure);

        assertThatThrownBy(() -> facade.investigate(5L, 2L, request)).isSameAs(failure);

        assertThat(messages().get(1)).isEqualTo("[GAME][afterThrowing] investigate session=2 -> SESSION_ENDED");
        assertThat(logs.list.get(1).getLevel()).isEqualTo(Level.INFO);
        assertThat(messages().get(2)).contains("-> SESSION_ENDED (");
        assertThat(messages()).noneMatch(line -> line.contains("[GAME][afterReturning]")
                || line.contains(failure.getMessage()));
    }

    @Test
    @DisplayName("예상하지 못한 예외도 그대로 던지며, 재생할 기록이 없으면 원래 예외 종류를 WARN으로 남긴다")
    void unexpectedExceptionPassesThrough() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException(SECRET);
        when(investigationService.investigate(command)).thenThrow(failure);
        when(replayTarget.replayIfRecorded(command)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> facade.investigate(5L, 2L, request)).isSameAs(failure);

        assertThat(messages().get(1))
                .isEqualTo("[GAME][afterThrowing] investigate session=2 -> DataIntegrityViolationException");
        assertThat(logs.list.get(1).getLevel()).isEqualTo(Level.WARN);
        assertThat(messages().get(2)).doesNotContain("재생");
        assertThat(messages()).noneMatch(line -> line.contains(SECRET));
        assertThat(logs.list).allSatisfy(event -> assertThat(event.getThrowableProxy()).isNull());
    }

    @Test
    @DisplayName("@After: 성공하면 after 다음, 요약 앞에 END 로그를 남긴다")
    void endLogOnSuccess() {
        when(investigationService.investigate(command)).thenReturn(new ActionOutcome.Completed(response));

        facade.investigate(5L, 2L, request);

        assertThat(allMessages()).hasSize(4);
        assertThat(allMessages().get(2)).isEqualTo("[GAME][after] END action=INVESTIGATE user=5 session=2 처리");
        assertThat(allMessages()).noneMatch(line -> line.contains(SECRET) || line.contains(REQUEST_ID));
    }

    @Test
    @DisplayName("@After: 예외가 나도 error 다음, 요약 앞에 END 로그를 남긴다")
    void endLogOnFailure() {
        when(investigationService.investigate(command)).thenThrow(new SessionEndedException());

        assertThatThrownBy(() -> facade.investigate(5L, 2L, request)).isInstanceOf(SessionEndedException.class);

        assertThat(allMessages()).hasSize(4);
        assertThat(allMessages().get(1)).startsWith("[GAME][afterThrowing]");
        assertThat(allMessages().get(2)).isEqualTo("[GAME][after] END action=INVESTIGATE user=5 session=2 처리");
    }

    /** END를 뺀 로그. END는 allMessages()로 확인한다. */
    private List<String> messages() {
        return allMessages().stream().filter(line -> !line.startsWith("[GAME][after] END ")).toList();
    }

    private List<String> allMessages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static <T> T proxy(T target, GameActionLoggingAspect aspect) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(aspect);
        return factory.getProxy();
    }
}
