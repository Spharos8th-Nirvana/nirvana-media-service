package com.nirvana.media.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fasterxml.jackson.annotation.JsonInclude;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 이벤트가 팀 공통 봉투 형식의 PENDING으로 저장되는지 확인한다. Repository는 가짜(Mock)다. (MED-INT-02)
@ExtendWith(MockitoExtension.class)
class OutboxEventRecorderTest {

	private static final UUID AGGREGATE_UUID = UUID.randomUUID();

	private final ObjectMapper objectMapper = JsonMapper.builder().build();

	@Mock
	private OutboxEventRepository outboxEventRepository;
	private OutboxEventRecorder outboxEventRecorder;

	@BeforeEach
	void setUp() {
		outboxEventRecorder = new OutboxEventRecorder(outboxEventRepository, objectMapper);
	}

	@Test
	void 넘긴_대상과_이벤트_종류로_PENDING을_저장하고_키는_aggregateUuid다() {
		OutboxEvent event = recordAndCapture();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getAttemptCount()).isZero();
		assertThat(event.getAggregateType()).isEqualTo("MEDIA");
		assertThat(event.getAggregateUuid()).isEqualTo(AGGREGATE_UUID);
		assertThat(event.getEventType()).isEqualTo("OperatorDocumentRegistered");
		assertThat(event.messageKey()).isEqualTo(AGGREGATE_UUID.toString());
	}

	@Test
	@SuppressWarnings("unchecked")
	void 봉투를_팀_순서대로_쓰고_eventId는_아웃박스_행과_같다() {
		OutboxEvent event = recordAndCapture();

		Map<String, Object> envelope = objectMapper.readValue(event.getPayload(), Map.class);
		assertThat(envelope.keySet()).containsExactly("eventId", "eventType", "schemaVersion", "occurredAt",
			"producer", "traceparent", "payload");
		assertThat(envelope.get("eventId")).isEqualTo(event.getEventId().toString());
		assertThat(envelope.get("eventType")).isEqualTo("OperatorDocumentRegistered");
		assertThat(envelope.get("schemaVersion")).isEqualTo(1);
		assertThat(envelope.get("producer")).isEqualTo("media-service");
		assertThat(envelope).containsEntry("traceparent", null);
		String occurredAt = (String) envelope.get("occurredAt");
		assertThat(occurredAt).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z");
		assertThat(Instant.parse(occurredAt)).isBeforeOrEqualTo(Instant.now());
	}

	@Test
	@SuppressWarnings("unchecked")
	void payload는_넘긴_객체를_그대로_담는다() {
		OutboxEvent event = recordAndCapture();

		Map<String, Object> envelope = objectMapper.readValue(event.getPayload(), Map.class);
		assertThat(envelope.get("payload")).isEqualTo(Map.of("mediaUuid", AGGREGATE_UUID.toString()));
	}

	@Test
	void 전역에서_null을_빼도록_설정해도_traceparent는_남는다() {
		ObjectMapper nonNullMapper = JsonMapper.builder()
			.changeDefaultPropertyInclusion(incl -> JsonInclude.Value.construct(JsonInclude.Include.NON_NULL,
				JsonInclude.Include.NON_NULL))
			.build();
		outboxEventRecorder = new OutboxEventRecorder(outboxEventRepository, nonNullMapper);

		OutboxEvent event = recordAndCapture();

		assertThat(event.getPayload()).contains("\"traceparent\":null");
	}

	private OutboxEvent recordAndCapture() {
		outboxEventRecorder.record("MEDIA", AGGREGATE_UUID, OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED,
			Map.of("mediaUuid", AGGREGATE_UUID));
		ArgumentCaptor<OutboxEvent> saved = ArgumentCaptor.forClass(OutboxEvent.class);
		verify(outboxEventRepository).save(saved.capture());
		return saved.getValue();
	}
}
