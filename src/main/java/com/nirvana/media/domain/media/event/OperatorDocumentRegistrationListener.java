package com.nirvana.media.domain.media.event;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import com.nirvana.media.domain.media.service.OperatorDocumentService;
import com.nirvana.media.global.kafka.InvalidEventException;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// Auth의 운영자 증빙 파일 등록 요청을 받아 처리로 넘긴다. 형식 오류는 InvalidEventException으로 DLT에 보낸다. (#51)
@Slf4j
@Component
@RequiredArgsConstructor
class OperatorDocumentRegistrationListener {

	private final ObjectMapper objectMapper;
	private final OperatorDocumentService operatorDocumentService;

	@KafkaListener(topics = "${media.operator-document-requested-topic}")
	void receive(ConsumerRecord<String, String> record) {
		OperatorDocumentRegistrationRequestedEvent event = parse(record);
		if (!event.isRegistrationRequested()) {
			log.info("Ignoring unsupported operator document event. eventId={} eventType={}",
				event.eventId(), event.eventType());
			return;
		}
		if (!event.hasValidPayload()) {
			throw new InvalidEventException("Invalid operator document payload");
		}
		if (!event.isKeyedBy(record.key())) {
			throw new InvalidEventException("Operator document record key does not match applicationUuid");
		}
		process(event);
	}

	// 메시지 내용은 예외 메시지에 넣지 않는다.
	private OperatorDocumentRegistrationRequestedEvent parse(ConsumerRecord<String, String> record) {
		if (record.value() == null) {
			throw new InvalidEventException("Operator document event value is null");
		}
		OperatorDocumentRegistrationRequestedEvent event;
		try {
			event = objectMapper.readValue(record.value(), OperatorDocumentRegistrationRequestedEvent.class);
		} catch (JacksonException exception) {
			throw new InvalidEventException("Operator document event is not readable JSON", exception);
		}
		if (event == null || !event.hasValidEnvelope()) {
			throw new InvalidEventException("Invalid operator document envelope");
		}
		return event;
	}

	// 동시 중복으로 키가 겹치면 처리 기록이 있을 때만 조용히 끝낸다.
	private void process(OperatorDocumentRegistrationRequestedEvent event) {
		try {
			operatorDocumentService.register(event);
		} catch (DataIntegrityViolationException exception) {
			if (!operatorDocumentService.isProcessed(event.eventId())) {
				throw exception;
			}
			log.info("Operator document event already processed concurrently. eventId={}", event.eventId());
		}
	}
}
