package com.nirvana.media.domain.media.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.nirvana.media.domain.media.service.MediaEventService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// media-lifecycle 토픽을 받아 이벤트 종류별 처리로 넘긴다. (MED-INT-02)
// 형식이 틀린 메시지는 다시 받아도 고쳐지지 않으므로 기록하고 버린다. 그 밖의 예외는 던져 Kafka 재시도에 맡긴다.
@Slf4j
@Component
@RequiredArgsConstructor
class MediaLifecycleListener {

	private final ObjectMapper objectMapper;
	private final MediaEventService mediaEventService;

	@KafkaListener(topics = "${media.lifecycle-topic}")
	void receive(ConsumerRecord<String, String> record) {
		MediaLifecycleEvent event = parse(record);
		if (event == null) {
			return;
		}
		if (!event.isAttached()) {
			log.info("Ignoring unsupported media lifecycle event. eventId={} eventType={}",
				event.eventId(), event.eventType());
			return;
		}
		attach(event);
	}

	// 형식이 틀리거나 필수값이 없으면 null이다. 메시지 내용은 로그에 남기지 않는다.
	private MediaLifecycleEvent parse(ConsumerRecord<String, String> record) {
		if (record.value() == null) {
			logInvalidRecord(record);
			return null;
		}
		try {
			MediaLifecycleEvent event = objectMapper.readValue(record.value(), MediaLifecycleEvent.class);
			if (event == null || !event.hasRequiredFields()) {
				logInvalidRecord(record);
				return null;
			}
			return event;
		} catch (JacksonException exception) {
			logInvalidRecord(record);
			return null;
		}
	}

	// 같은 eventId가 동시에 처리되면 늦은 쪽은 processedEvents 키 중복으로 롤백된다.
	// 처리 기록이 정말 있을 때만 중복으로 보고 끝낸다. 다른 제약 위반은 던져 재시도에 맡긴다.
	private void attach(MediaLifecycleEvent event) {
		try {
			mediaEventService.attach(event);
		} catch (DataIntegrityViolationException exception) {
			if (!mediaEventService.isProcessed(event.eventId())) {
				throw exception;
			}
			log.info("Media lifecycle event already processed concurrently. eventId={}", event.eventId());
		}
	}

	private void logInvalidRecord(ConsumerRecord<String, String> record) {
		log.warn("Discarding invalid media lifecycle event. topic={} partition={} offset={}",
			record.topic(), record.partition(), record.offset());
	}
}
