package com.nirvana.media.domain.media.service;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.event.MediaLifecycleEvent;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;
import com.nirvana.media.global.kafka.ProcessedEvent;
import com.nirvana.media.global.kafka.ProcessedEventRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// 도메인 서비스가 보낸 media-lifecycle 이벤트로 파일 상태를 바꾼다. (MED-INT-02)
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaEventService {

	private final MediaRepository mediaRepository;
	private final ProcessedEventRepository processedEventRepository;

	// 처음 받은 이벤트면 파일마다 TEMP에서 ATTACHED로 바꾼다. (MED-ATT-01, MED-ATT-03)
	@Transactional
	public void attach(MediaLifecycleEvent event) {
		if (!recordProcessing(event)) {
			return;
		}
		Map<UUID, Media> mediaByUuid = getMediaByUuid(event);
		event.payload().mediaUuids().stream()
			.distinct()
			.forEach(mediaUuid -> attachMedia(event, mediaUuid, mediaByUuid.get(mediaUuid)));
	}

	// 처음 받은 이벤트면 파일마다 삭제 표시를 한다. S3 파일은 삭제 배치가 지운다. (MED-DEL-01)
	@Transactional
	public void detach(MediaLifecycleEvent event) {
		if (!recordProcessing(event)) {
			return;
		}
		Map<UUID, Media> mediaByUuid = getMediaByUuid(event);
		event.payload().mediaUuids().stream()
			.distinct()
			.forEach(mediaUuid -> detachMedia(event, mediaUuid, mediaByUuid.get(mediaUuid)));
	}

	// 처리 기록에 eventId가 있는지 본다. 저장 중 키 충돌이 정말 중복 때문인지 가릴 때 쓴다.
	@Transactional(readOnly = true)
	public boolean isProcessed(UUID eventId) {
		return processedEventRepository.existsById(eventId);
	}

	// 처리 기록을 남기고, 이미 처리한 eventId면 false를 돌려준다.
	// 먼저 flush해 같은 eventId가 동시에 오면 늦은 쪽이 파일을 건드리기 전에 키 중복으로 실패하게 한다.
	private boolean recordProcessing(MediaLifecycleEvent event) {
		if (processedEventRepository.existsById(event.eventId())) {
			log.info("Skipping already processed media lifecycle event. eventId={}", event.eventId());
			return false;
		}
		processedEventRepository.saveAndFlush(ProcessedEvent.of(event.eventId(), event.eventType()));
		return true;
	}

	// 붙일 수 없는 파일은 오류를 기록하고 건너뛴다. 다른 파일은 계속 붙인다. (MED-ATT-02)
	private void attachMedia(MediaLifecycleEvent event, UUID mediaUuid, Media media) {
		if (media == null) {
			logAttachFailure(event, mediaUuid, ErrorCode.MEDIA_NOT_FOUND);
			return;
		}
		try {
			media.attach(event.payload().actorUuid());
		} catch (BusinessException exception) {
			logAttachFailure(event, mediaUuid, exception.getErrorCode());
		}
	}

	// 없는 파일은 오류를 기록하고 건너뛴다. 이미 삭제된 파일은 그대로 끝난다.
	private void detachMedia(MediaLifecycleEvent event, UUID mediaUuid, Media media) {
		if (media == null) {
			log.error("Failed to detach media. eventId={} mediaUuid={} reason={}", event.eventId(), mediaUuid,
				ErrorCode.MEDIA_NOT_FOUND.getCode());
			return;
		}
		media.markDeleted(event.payload().actorUuid());
	}

	// 다건 조회: 이벤트에 든 파일을 한 번의 쿼리로 읽는다. 붙음·빠짐 처리에서 쓴다.
	// 비공개 파일은 붙이거나 뗄 수 없어 없는 파일로 본다.
	private Map<UUID, Media> getMediaByUuid(MediaLifecycleEvent event) {
		return mediaRepository.findAllByUuidIn(event.payload().mediaUuids()).stream()
			.filter(media -> !media.isPrivateFile())
			.collect(Collectors.toMap(Media::getUuid, Function.identity()));
	}

	private static void logAttachFailure(MediaLifecycleEvent event, UUID mediaUuid, ErrorCode reason) {
		log.error("Failed to attach media. eventId={} mediaUuid={} reason={}", event.eventId(), mediaUuid,
			reason.getCode());
	}
}
