package com.nirvana.media.domain.media.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MediaService {

	private final MediaRepository mediaRepository;

	// 파일을 한 번에 읽고 요청 순서대로 파일마다 붙일 수 있는지 판정한다. 상태는 바꾸지 않는다. (MED-GET-04, MED-INT-01)
	@Transactional(readOnly = true)
	public AttachabilityCheckResponse checkAttachability(AttachabilityCheckRequest request) {
		Map<UUID, Media> mediaByUuid = getMediaByUuid(request.mediaUuids());
		List<MediaAttachability> results = request.mediaUuids().stream()
			.map(mediaUuid -> checkAttachability(mediaUuid, mediaByUuid.get(mediaUuid), request.userUuid()))
			.toList();
		return AttachabilityCheckResponse.from(results);
	}

	// 없는 파일은 삭제된 파일과 같은 MEDIA_NOT_FOUND다. (MED-GET-02)
	private static MediaAttachability checkAttachability(UUID mediaUuid, Media media, UUID userUuid) {
		if (media == null) {
			return MediaAttachability.fail(mediaUuid, ErrorCode.MEDIA_NOT_FOUND);
		}
		return media.findAttachFailure(userUuid)
			.map(reason -> MediaAttachability.fail(mediaUuid, reason))
			.orElseGet(() -> MediaAttachability.pass(mediaUuid));
	}

	// 다건 조회: 연결 가능 여부 확인에서 쓴다. 파일마다 쿼리하지 않으려고 한 번에 읽는다.
	private Map<UUID, Media> getMediaByUuid(List<UUID> mediaUuids) {
		return mediaRepository.findAllByUuidIn(mediaUuids).stream()
			.collect(Collectors.toMap(Media::getUuid, Function.identity()));
	}
}
