package com.metamong.memorytrace.game.logging;

import com.metamong.memorytrace.game.entity.ActionType;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 이 게임 행동을 로깅한다 ({@link GameActionLoggingAspect}). 게임 행동의 Facade 메서드에 붙이며,
 * 메서드는 {@code userId}, {@code sessionId}라는 인자와 {@code GameActionRequest} 인자를 받는다.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface LogGameAction {

    ActionType value();
}
