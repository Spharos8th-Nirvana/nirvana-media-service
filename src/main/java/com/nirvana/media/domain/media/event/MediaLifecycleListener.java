package com.nirvana.media.domain.media.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.nirvana.media.domain.media.service.MediaEventService;
import com.nirvana.media.global.kafka.InvalidEventException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// media-lifecycle 토픽을 받아 이벤트 종류별 처리로 넘긴다. (MED-INT-02)
// 형식 오류는 InvalidEventException, 그 밖의 예외는 그대로 던져 KafkaErrorHandlerConfig의 규칙에 맡긴다.
@Slf4j
@Component
@RequiredArgsConstructor
class MediaLifecycleListener {

	private final ObjectMapper objectMapper;
	private final MediaEventService mediaEventService;

	@KafkaListener(topics = "${media.lifecycle-topic}")
	void receive(ConsumerRecord<String, String> record) {
		MediaLifecycleEvent event = parse(record);
		if (!event.isAttached() && !event.isDetached()) {
			log.info("Ignoring unsupported media lifecycle event. eventId={} eventType={}",
				event.eventId(), event.eventType());
			return;
		}
		if (!event.hasValidPayload()) {
			throw new InvalidEventException("Invalid media lifecycle payload");
		}
		if (!event.isKeyedBy(record.key())) {
			throw new InvalidEventException("Media lifecycle record key does not match payload owner");
		}
		process(event);
	}

	// 메시지 내용은 예외 메시지에 넣지 않는다.
	private MediaLifecycleEvent parse(ConsumerRecord<String, String> record) {
		if (record.value() == null) {
			throw new InvalidEventException("Media lifecycle event value is null");
		}
		MediaLifecycleEvent event;
		try {
			event = objectMapper.readValue(record.value(), MediaLifecycleEvent.class);
		} catch (JacksonException exception) {
			throw new InvalidEventException("Media lifecycle event is not readable JSON", exception);
		}
		if (event == null || !event.hasValidEnvelope()) {
			throw new InvalidEventException("Invalid media lifecycle envelope");
		}
		return event;
	}

	// 이벤트 종류에 맞는 처리로 넘긴다. 동시 중복으로 키가 겹치면 처리 기록이 있을 때만 조용히 끝낸다.
	private void process(MediaLifecycleEvent event) {
		try {
			if (event.isAttached()) {
				mediaEventService.attach(event);
			} else {
				mediaEventService.detach(event);
			}
		} catch (DataIntegrityViolationException exception) {
			if (!mediaEventService.isProcessed(event.eventId())) {
				throw exception;
			}
			log.info("Media lifecycle event already processed concurrently. eventId={}", event.eventId());
		}
	}
}
