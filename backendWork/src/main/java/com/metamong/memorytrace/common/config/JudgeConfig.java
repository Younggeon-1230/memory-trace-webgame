package com.metamong.memorytrace.common.config;

import com.metamong.memorytrace.judge.JudgeRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 판정기 레지스트리를 빈으로 등록한다. judge 패키지는 스프링을 모르게 두려고 설정을 밖에 둔다.
 * 판정기가 빠졌거나 중복이면 빈을 만들지 못해 서버가 시작되지 않는다.
 */
@Configuration
public class JudgeConfig {

    @Bean
    public JudgeRegistry judgeRegistry() {
        return JudgeRegistry.standard();
    }
}
