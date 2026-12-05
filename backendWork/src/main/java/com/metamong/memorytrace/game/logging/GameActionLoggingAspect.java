package com.metamong.memorytrace.game.logging;

import com.metamong.memorytrace.common.error.ApiException;
import com.metamong.memorytrace.game.dto.ActionResponse;
import com.metamong.memorytrace.game.dto.GameActionRequest;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.After;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.AfterThrowing;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

/**
 * 게임 행동 로깅 (docs/backend_design.md 6.12). 기록만 하며 인자·반환값·예외를 바꾸지 않는다.
 *
 * <p>로그에는 요청이 보낸 식별자와 결과 요약만 남긴다. 응답의 message·state, 예외 문구, 단서·포켓몬 이름,
 * 판정 규칙, 진상은 남기지 않으며 requestId는 앞 8자리만 남긴다. 로그를 만들다 난 오류는 삼켜서
 * 게임 행동의 결과에 영향이 없게 한다(게임 행동의 예외는 삼키지 않는다).
 */
@Slf4j
@Aspect
@Component
public class GameActionLoggingAspect {

    private static final int REQUEST_ID_PREFIX = 8;
    private static final String UNKNOWN = "?";

    /** 지금 스레드에서 로깅 중인 행동. 재생은 Facade 안에서 같은 스레드로 호출된다. */
    private final ThreadLocal<Execution> current = new ThreadLocal<>();

    @Pointcut("execution(public * com.metamong.memorytrace.game.service..*(..))")
    void gameServiceLayer() {
    }

    @Pointcut("@annotation(logGameAction)")
    void annotated(LogGameAction logGameAction) {
    }

    /** 로깅 대상: 게임 서비스 계층 안에서 어노테이션을 붙인 메서드 */
    @Pointcut("gameServiceLayer() && annotated(logGameAction)")
    void gameAction(LogGameAction logGameAction) {
    }

    @Pointcut("execution(public * com.metamong.memorytrace.game.service.ActionReplayService.*(..))")
    void replayExecution() {
    }

    /** 처리 시간과 한 줄 요약. 받은 반환값을 그대로 돌려주고, 예외는 같은 객체를 다시 던진다. */
    @Around("gameAction(logGameAction)")
    public Object measure(ProceedingJoinPoint joinPoint, LogGameAction logGameAction) throws Throwable {
        Execution execution = new Execution();
        current.set(execution);
        long startedAt = System.nanoTime();
        try {
            Object response = joinPoint.proceed();
            safely(() -> execution.outcome = describeResult(response, execution));
            return response;
        } catch (Throwable failure) {
            safely(() -> execution.outcome = errorCode(failure));
            throw failure;
        } finally {
            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;
            current.remove();
            safely(() -> {
                Call call = Call.of(joinPoint, logGameAction);
                log.info("[GAME][around] session={} user={} {} {} -> {} ({}ms)", call.sessionId(), call.userId(),
                        call.actionType(), call.target(), execution.outcome, elapsedMillis);
            });
        }
    }

    @Before("gameAction(logGameAction)")
    public void logRequest(JoinPoint joinPoint, LogGameAction logGameAction) {
        safely(() -> {
            Call call = Call.of(joinPoint, logGameAction);
            log.info("[GAME][before] {} user={} session={} {} {} req={}", call.method(), call.userId(),
                    call.sessionId(), call.actionType(), call.target(), call.requestIdPrefix());
        });
    }

    @AfterReturning(pointcut = "gameAction(logGameAction)", returning = "response")
    public void logResponse(JoinPoint joinPoint, LogGameAction logGameAction, Object response) {
        safely(() -> {
            Call call = Call.of(joinPoint, logGameAction);
            log.info("[GAME][afterReturning] {} session={} -> {}", call.method(), call.sessionId(),
                    describeResult(response, current.get()));
        });
    }

    /** 4xx로 나가는 업무 오류는 INFO, 그 밖의 예외는 WARN. 문구는 남기지 않고 코드나 예외 종류만 남긴다. */
    @AfterThrowing(pointcut = "gameAction(logGameAction)", throwing = "failure")
    public void logFailure(JoinPoint joinPoint, LogGameAction logGameAction, Throwable failure) {
        safely(() -> {
            Call call = Call.of(joinPoint, logGameAction);
            if (failure instanceof ApiException) {
                log.info("[GAME][afterThrowing] {} session={} -> {}", call.method(), call.sessionId(), errorCode(failure));
            } else {
                log.warn("[GAME][afterThrowing] {} session={} -> {}", call.method(), call.sessionId(), errorCode(failure));
            }
        });
    }

    /**
     * 성공·실패와 관계없이 항상 남기는 종료 로그 (try-finally의 finally). 같은 Aspect 안에서
     * {@code @AfterReturning}·{@code @AfterThrowing} 다음, {@code @Around} 종료 전에 실행된다.
     * 끝의 처리/재생은 재전송의 재생이었는지를 뜻하며 성공 여부가 아니다.
     */
    @After("gameAction(logGameAction)")
    public void logEnd(JoinPoint joinPoint, LogGameAction logGameAction) {
        safely(() -> {
            Call call = Call.of(joinPoint, logGameAction);
            log.info("[GAME][after] END action={} user={} session={} {}", call.actionType(), call.userId(),
                    call.sessionId(), handled(current.get()));
        });
    }

    /** 재생 서비스가 결과를 돌려주면 이번 행동을 재생으로 표시한다. 기록이 없어 빈 값이면 표시하지 않는다. */
    @AfterReturning(pointcut = "replayExecution()", returning = "replayed")
    public void markReplay(Object replayed) {
        Execution execution = current.get();
        if (execution != null && !(replayed instanceof Optional<?> optional && optional.isEmpty())) {
            execution.replayed = true;
        }
    }

    private static String describeResult(Object response, Execution execution) {
        if (!(response instanceof ActionResponse action)) {
            return UNKNOWN;
        }
        return "%s %+d %s".formatted(action.result(), action.scoreDelta(), handled(execution));
    }

    private static String handled(Execution execution) {
        return execution != null && execution.replayed ? "재생" : "처리";
    }

    private static String errorCode(Throwable failure) {
        return failure instanceof ApiException api
                ? api.getErrorCode().name()
                : failure.getClass().getSimpleName();
    }

    private static void safely(Runnable logging) {
        try {
            logging.run();
        } catch (RuntimeException e) {
            log.warn("[GAME] 로그를 만들지 못했습니다: {}", e.getClass().getSimpleName());
        }
    }

    private static final class Execution {

        private boolean replayed;
        private String outcome = UNKNOWN;
    }

    /** 조인포인트의 인자에서 꺼낸, 로그에 남겨도 되는 값. 찾지 못한 값은 {@code ?}이다. */
    private record Call(String method, Object userId, Object sessionId, String actionType, String target,
                        String requestIdPrefix) {

        static Call of(JoinPoint joinPoint, LogGameAction logGameAction) {
            MethodSignature signature = (MethodSignature) joinPoint.getSignature();
            String[] names = signature.getParameterNames();
            Object[] args = joinPoint.getArgs();
            Object userId = UNKNOWN;
            Object sessionId = UNKNOWN;
            GameActionRequest request = null;
            for (int index = 0; index < args.length; index++) {
                if (args[index] instanceof GameActionRequest found) {
                    request = found;
                } else if (names != null && "userId".equals(names[index])) {
                    userId = args[index];
                } else if (names != null && "sessionId".equals(names[index])) {
                    sessionId = args[index];
                }
            }
            return new Call(signature.getName(), userId, sessionId, logGameAction.value().name(),
                    target(request), prefix(request));
        }

        private static String target(GameActionRequest request) {
            if (request == null) {
                return UNKNOWN;
            }
            StringBuilder target = new StringBuilder();
            if (request.clueId() != null) {
                target.append("clue=").append(request.clueId());
            }
            if (request.caseSuspectId() != null) {
                target.append(target.isEmpty() ? "" : " ").append("suspect=").append(request.caseSuspectId());
            }
            return target.isEmpty() ? UNKNOWN : target.toString();
        }

        private static String prefix(GameActionRequest request) {
            String requestId = request == null ? null : request.requestId();
            if (requestId == null) {
                return UNKNOWN;
            }
            return requestId.substring(0, Math.min(REQUEST_ID_PREFIX, requestId.length()));
        }
    }
}
