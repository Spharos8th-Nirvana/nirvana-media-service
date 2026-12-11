package com.nirvana.media.domain.media.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationRequestedEvent;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationRequestedEvent.Document;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationRequestedEvent.Payload;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationResult;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationResult.ReasonCode;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.kafka.ProcessedEvent;
import com.nirvana.media.global.kafka.ProcessedEventRepository;
import com.nirvana.media.global.outbox.OutboxEventRecorder;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 운영자 가입 증빙 파일 정보를 검증해 비공개로 저장하고 결과를 아웃박스에 기록한다. S3는 보지 않는다. (#51)
@Slf4j
@Service
@RequiredArgsConstructor
public class OperatorDocumentService {

	private final MediaRepository mediaRepository;
	private final ProcessedEventRepository processedEventRepository;
	private final OutboxEventRecorder outboxEventRecorder;

	// 처리 기록 → 규칙 검증 → uuid 겹침 확인 → 새 파일만 저장 → 결과 기록을 한 트랜잭션에서 한다.
	@Transactional
	public void register(OperatorDocumentRegistrationRequestedEvent event) {
		if (!recordProcessing(event)) {
			return;
		}
		Payload payload = event.payload();
		if (!payload.hasValidDocuments()) {
			recordFailed(payload, ReasonCode.INVALID_DOCUMENT);
			return;
		}
		Map<UUID, Media> registered = getMediaByUuid(payload.documents());
		if (!isAllSameUpload(registered, payload)) {
			recordFailed(payload, ReasonCode.MEDIA_ALREADY_EXISTS);
			return;
		}
		saveNewDocuments(payload, registered);
		recordRegistered(payload);
	}

	// 처리 기록에 eventId가 있는지 본다. 저장 중 키 충돌이 정말 중복 때문인지 가릴 때 쓴다.
	@Transactional(readOnly = true)
	public boolean isProcessed(UUID eventId) {
		return processedEventRepository.existsById(eventId);
	}

	// 같은 eventId가 동시에 오면 늦은 쪽이 저장 전에 키 중복으로 실패하게 먼저 flush한다.
	private boolean recordProcessing(OperatorDocumentRegistrationRequestedEvent event) {
		if (processedEventRepository.existsById(event.eventId())) {
			log.info("Skipping already processed operator document event. eventId={}", event.eventId());
			return false;
		}
		processedEventRepository.saveAndFlush(ProcessedEvent.of(event.eventId(), event.eventType()));
		return true;
	}

	// 이미 있는 uuid는 같은 운영자가 같은 경로로 저장한 것이어야 한다. 다시 받은 요청이면 다시 저장하지 않는다.
	private static boolean isAllSameUpload(Map<UUID, Media> registered, Payload payload) {
		return payload.documents().stream()
			.filter(document -> registered.containsKey(document.extractMediaUuid()))
			.allMatch(document -> registered.get(document.extractMediaUuid())
				.isSameUpload(document.storageKey(), payload.operatorUuid()));
	}

	// 확인과 저장 사이에 같은 uuid가 먼저 저장되면 유니크 키 위반으로 롤백되고, 다시 받을 때 겹침으로 판정된다.
	private void saveNewDocuments(Payload payload, Map<UUID, Media> registered) {
		List<Media> newFiles = payload.documents().stream()
			.filter(document -> !registered.containsKey(document.extractMediaUuid()))
			.map(document -> Media.createPrivateFile(document.extractMediaUuid(), document.mimeType(),
				document.originalFileName(), document.storageKey(), document.fileSize(), payload.operatorUuid()))
			.toList();
		if (!newFiles.isEmpty()) {
			mediaRepository.saveAllAndFlush(newFiles);
		}
	}

	private void recordRegistered(Payload payload) {
		List<UUID> fileUuids = payload.documents().stream().map(Document::extractMediaUuid).toList();
		outboxEventRecorder.record(OperatorDocumentRegistrationResult.AGGREGATE_TYPE, payload.applicationUuid(),
			OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED,
			new OperatorDocumentRegistrationResult.Registered(payload.applicationUuid(), payload.operatorUuid(),
				fileUuids));
	}

	private void recordFailed(Payload payload, ReasonCode reasonCode) {
		log.warn("Operator document registration failed. applicationUuid={} reason={}", payload.applicationUuid(),
			reasonCode);
		outboxEventRecorder.record(OperatorDocumentRegistrationResult.AGGREGATE_TYPE, payload.applicationUuid(),
			OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTRATION_FAILED,
			new OperatorDocumentRegistrationResult.Failed(payload.applicationUuid(), payload.operatorUuid(),
				reasonCode));
	}

	// 다건 조회: 요청 파일을 한 번의 쿼리로 읽는다. uuid 겹침과 다시 받은 요청을 가릴 때 쓴다.
	private Map<UUID, Media> getMediaByUuid(List<Document> documents) {
		return mediaRepository.findAllByUuidIn(documents.stream().map(Document::extractMediaUuid).toList()).stream()
			.collect(Collectors.toMap(Media::getUuid, Function.identity()));
	}
}
