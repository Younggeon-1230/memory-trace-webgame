package com.metamong.memorytrace.common.config;

import com.metamong.memorytrace.common.security.OriginProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** 운영(prod)에서만 허용 Origin 설정을 읽는다. 이 설정이 있으면 SecurityConfig가 Origin 검사를 켠다. */
@Configuration
@Profile("prod")
@EnableConfigurationProperties(OriginProperties.class)
public class OriginCheckConfig {
}
