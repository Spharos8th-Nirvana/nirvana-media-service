package com.nirvana.media.global.kafka;

import java.time.Duration;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

// 브로커 자동 생성 대신 앱이 뜰 때 원본·DLT 토픽을 만든다. 이미 있으면 그대로 둔다. (K-10)
@Configuration
public class KafkaTopicConfig {

	static final int PARTITIONS = 3;
	static final Duration LIFECYCLE_RETENTION = Duration.ofDays(7);
	static final Duration DLT_RETENTION = Duration.ofDays(14);

	private final int replicationFactor;

	KafkaTopicConfig(@Value("${media.kafka-replication-factor}") int replicationFactor) {
		this.replicationFactor = replicationFactor;
	}

	@Bean
	NewTopic mediaLifecycleTopic(@Value("${media.lifecycle-topic}") String topic) {
		return topic(topic, LIFECYCLE_RETENTION);
	}

	@Bean
	NewTopic mediaLifecycleDltTopic(@Value("${media.lifecycle-dlt-topic}") String topic) {
		return topic(topic, DLT_RETENTION);
	}

	private NewTopic topic(String name, Duration retention) {
		return TopicBuilder.name(name)
			.partitions(PARTITIONS)
			.replicas(replicationFactor)
			.config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(retention.toMillis()))
			.build();
	}
}
