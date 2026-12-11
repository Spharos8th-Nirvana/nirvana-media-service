package com.nirvana.media.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

// 주기적으로 도는 작업(@Scheduled)을 켠다. 아웃박스 발송기가 쓴다.
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
