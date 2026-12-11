package com.nirvana.media.global.outbox;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.annotation.JsonInclude;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

// 업무 데이터를 저장하는 트랜잭션 안에서 아웃박스 이벤트를 기록한다. 트랜잭션 밖에서 부르면 실패한다. (MED-INT-02)
@Component
@RequiredArgsConstructor
public class OutboxEventRecorder {

	public static final String OPERATOR_DOCUMENT_REGISTERED = "OperatorDocumentRegistered";
	public static final String OPERATOR_DOCUMENT_REGISTRATION_FAILED = "OperatorDocumentRegistrationFailed";
	static final String PRODUCER = "media-service";
	static final int SCHEMA_VERSION = 1;
	// 분산 추적을 붙이기 전까지 traceparent는 null로 보낸다.
	private static final String NO_TRACEPARENT = null;

	private final OutboxEventRepository outboxEventRepository;
	private final ObjectMapper objectMapper;

	// 이벤트를 팀 공통 봉투에 담아 PENDING으로 저장한다. Kafka 키는 aggregateUuid다.
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(String aggregateType, UUID aggregateUuid, String eventType, Object payload) {
		UUID eventId = UUID.randomUUID();
		EventEnvelope envelope = new EventEnvelope(eventId, eventType, SCHEMA_VERSION,
			Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(), PRODUCER, NO_TRACEPARENT, payload);
		outboxEventRepository.save(OutboxEvent.pending(eventId, aggregateType, aggregateUuid, eventType,
			objectMapper.writeValueAsString(envelope), LocalDateTime.now()));
	}

	// 팀 공통 이벤트 봉투. eventId는 outbox 행과 같고, occurredAt은 UTC 초 단위(예: 2026-12-05T03:00:00Z)다.
	record EventEnvelope(UUID eventId, String eventType, int schemaVersion, String occurredAt, String producer,
		@JsonInclude(JsonInclude.Include.ALWAYS) String traceparent, Object payload) {
	}
}
