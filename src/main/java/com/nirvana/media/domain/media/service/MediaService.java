package com.nirvana.media.domain.media.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.dto.RegisterMediaRequest;
import com.nirvana.media.domain.media.dto.RegisterMediaRequest.MediaFile;
import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaMimeType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.auth.Requester;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

@Service
public class MediaService {

	private final MediaRepository mediaRepository;
	// 끝에 '/'가 있는 CDN 주소. 여기에 storageKey를 붙여 mediaUrl을 만든다. (MED-UPL-04, MED-NFR-01)
	private final String cdnBaseUrl;

	public MediaService(MediaRepository mediaRepository, @Value("${media.cdn-base-url}") String cdnBaseUrl) {
		this.mediaRepository = mediaRepository;
		this.cdnBaseUrl = cdnBaseUrl;
	}

	// 파일마다 Media 생성 → 이미 저장된 uuid 확인 → 한 번에 저장. 응답은 요청 순서와 같다. (MED-UPL-01 ~ MED-UPL-05)
	@Transactional
	public List<RegisterMediaResponse> registerMedia(Requester requester, RegisterMediaRequest request) {
		List<Media> mediaList = request.files().stream()
			.map(file -> createMedia(file, requester.accountUuid()))
			.toList();
		validateNotRegistered(mediaList);
		return saveAll(mediaList).stream()
			.map(RegisterMediaResponse::from)
			.toList();
	}

	// 올린 사람은 요청 본문이 아니라 인증된 요청자 UUID다. (MED-UPL-05)
	private Media createMedia(MediaFile file, UUID uploaderUuid) {
		MediaMimeType mimeType = getMimeType(file.mimeType());
		return Media.create(file.extractMediaUuid(), mimeType.getMediaType(), mimeType.getValue(),
			file.originalFileName(), cdnBaseUrl + file.storageKey(), file.storageKey(), file.fileSize(), uploaderUuid);
	}

	// 하나라도 이미 있으면 아무것도 저장하지 않는다.
	private void validateNotRegistered(List<Media> mediaList) {
		List<UUID> uuids = mediaList.stream().map(Media::getUuid).toList();
		if (mediaRepository.existsByUuidIn(uuids)) {
			throw new BusinessException(ErrorCode.MEDIA_ALREADY_EXISTS);
		}
	}

	// 확인과 저장 사이에 같은 uuid가 먼저 저장되면 UK_media_uuid 위반이 나므로 같은 409로 바꾼다.
	private List<Media> saveAll(List<Media> mediaList) {
		try {
			return mediaRepository.saveAllAndFlush(mediaList);
		} catch (DataIntegrityViolationException exception) {
			throw new BusinessException(ErrorCode.MEDIA_ALREADY_EXISTS);
		}
	}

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

	// 요청 DTO가 허용 형식만 통과시키므로 보통은 여기서 실패하지 않는다. (MED-UPL-03)
	private static MediaMimeType getMimeType(String mimeType) {
		return MediaMimeType.find(mimeType)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_TYPE_NOT_ALLOWED));
	}
}
