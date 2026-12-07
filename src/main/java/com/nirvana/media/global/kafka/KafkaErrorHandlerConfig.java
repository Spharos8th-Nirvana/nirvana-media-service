package com.nirvana.media.global.kafka;

import java.time.Duration;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

// 소비 실패 규칙: 형식 오류는 바로, 일시 오류는 재시도 후 DLT(원본과 같은 파티션)로 보낸다. (MED-NFR-04)
@Slf4j
@Configuration
public class KafkaErrorHandlerConfig {

	static final long INITIAL_INTERVAL_MS = Duration.ofSeconds(1).toMillis();
	static final double MULTIPLIER = 2.0;
	static final long MAX_INTERVAL_MS = Duration.ofSeconds(60).toMillis();
	static final long MAX_ELAPSED_TIME_MS = Duration.ofMinutes(10).toMillis();

	@Bean
	DefaultErrorHandler kafkaErrorHandler(KafkaOperations<?, ?> kafkaOperations, ObjectMapper objectMapper,
		@Value("${media.lifecycle-dlt-topic}") String dltTopic) {
		DeadLetterPublishingRecoverer deadLetter = new DeadLetterPublishingRecoverer(kafkaOperations,
			(record, exception) -> new TopicPartition(dltTopic, record.partition()));
		return errorHandler(deadLetter, objectMapper);
	}

	static DefaultErrorHandler errorHandler(ConsumerRecordRecoverer deadLetter, ObjectMapper objectMapper) {
		DefaultErrorHandler errorHandler = new DefaultErrorHandler((record, exception) -> {
			logFailure(record, exception, objectMapper);
			deadLetter.accept(record, exception);
		}, retryBackOff());
		errorHandler.addNotRetryableExceptions(InvalidEventException.class);
		return errorHandler;
	}

	static ExponentialBackOff retryBackOff() {
		ExponentialBackOff backOff = new ExponentialBackOff(INITIAL_INTERVAL_MS, MULTIPLIER);
		backOff.setMaxInterval(MAX_INTERVAL_MS);
		backOff.setMaxElapsedTime(MAX_ELAPSED_TIME_MS);
		return backOff;
	}

	// payload는 남기지 않는다. 형식 오류는 WARN, 재시도를 다 쓴 일시 오류는 ERROR.
	private static void logFailure(ConsumerRecord<?, ?> record, Exception exception, ObjectMapper objectMapper) {
		JsonNode envelope = readEnvelope(record, objectMapper);
		String eventId = envelope.path("eventId").asString(null);
		String eventType = envelope.path("eventType").asString(null);
		if (isInvalidEvent(exception)) {
			log.warn("Sending invalid event to DLT. eventId={} eventType={} topic={} partition={} offset={}",
				eventId, eventType, record.topic(), record.partition(), record.offset());
			return;
		}
		log.error("Sending event to DLT after retries. eventId={} eventType={} topic={} partition={} offset={}",
			eventId, eventType, record.topic(), record.partition(), record.offset());
	}

	// 로그용으로 eventId·eventType만 읽는다. 읽을 수 없으면 빈 객체다.
	private static JsonNode readEnvelope(ConsumerRecord<?, ?> record, ObjectMapper objectMapper) {
		if (!(record.value() instanceof String value)) {
			return objectMapper.createObjectNode();
		}
		try {
			return objectMapper.readTree(value);
		} catch (RuntimeException exception) {
			return objectMapper.createObjectNode();
		}
	}

	private static boolean isInvalidEvent(Exception exception) {
		for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
			if (cause instanceof InvalidEventException) {
				return true;
			}
		}
		return false;
	}
}
