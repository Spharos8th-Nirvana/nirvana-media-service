package com.nirvana.media.domain.media.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.dto.AdminMediaInfoResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.dto.RegisterMediaRequest;
import com.nirvana.media.domain.media.dto.RegisterMediaRequest.MediaFile;
import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaMimeType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.internalauth.CurrentAccount;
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

	// 이미 저장된 파일 조회 → 새 파일만 TEMP로 저장 → 요청 순서대로 응답. (MED-UPL-01 ~ MED-UPL-05)
	// 응답을 못 받은 프론트가 같은 값으로 다시 보내도 같은 결과가 나오게, 본인이 같은 경로로 저장한 파일은 그대로 돌려준다.
	@Transactional
	public List<RegisterMediaResponse> registerMedia(CurrentAccount account, RegisterMediaRequest request) {
		UUID uploaderUuid = account.accountId();
		List<MediaFile> files = request.files();
		Map<UUID, Media> registered = getMediaByUuid(files.stream().map(MediaFile::extractMediaUuid).toList());
		files.stream()
			.filter(file -> registered.containsKey(file.extractMediaUuid()))
			.forEach(file -> validateSameUpload(registered.get(file.extractMediaUuid()), file, uploaderUuid));

		List<Media> newMedia = files.stream()
			.filter(file -> !registered.containsKey(file.extractMediaUuid()))
			.map(file -> createMedia(file, uploaderUuid))
			.toList();
		Map<UUID, Media> mediaByUuid = new HashMap<>(registered);
		saveAll(newMedia).forEach(media -> mediaByUuid.put(media.getUuid(), media));

		return files.stream()
			.map(file -> RegisterMediaResponse.from(mediaByUuid.get(file.extractMediaUuid())))
			.toList();
	}

	// 같은 uuid가 남의 파일이거나, 다른 경로이거나, 삭제된 파일이면 다시 보낸 요청이 아니므로 409다.
	private static void validateSameUpload(Media media, MediaFile file, UUID uploaderUuid) {
		if (!media.isSameUpload(file.storageKey(), uploaderUuid)) {
			throw new BusinessException(ErrorCode.MEDIA_ALREADY_EXISTS);
		}
	}

	// 올린 사람은 요청 본문이 아니라 인증된 요청자 UUID다. (MED-UPL-05)
	private Media createMedia(MediaFile file, UUID uploaderUuid) {
		MediaMimeType mimeType = getMimeType(file.mimeType());
		return Media.create(file.extractMediaUuid(), mimeType.getMediaType(), mimeType.getValue(),
			file.originalFileName(), cdnBaseUrl + file.storageKey(), file.storageKey(), file.fileSize(), uploaderUuid);
	}

	// 확인과 저장 사이에 같은 uuid가 먼저 저장되면 UK_media_uuid 위반이 나므로 같은 409로 바꾼다.
	private List<Media> saveAll(List<Media> mediaList) {
		if (mediaList.isEmpty()) {
			return mediaList;
		}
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

	// 단건 조회: 관리자 화면에서 파일 정보와 storageKey를 읽는다. 없거나 삭제 표시면 MEDIA_NOT_FOUND다. (MED-GET-02)
	@Transactional(readOnly = true)
	public AdminMediaInfoResponse getAdminMediaInfo(UUID mediaUuid) {
		Media media = mediaRepository.findByUuidAndDeletedFalse(mediaUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
		return AdminMediaInfoResponse.from(media);
	}

	// 다건 조회: 파일 정보 저장과 연결 가능 여부 확인에서 쓴다. 파일마다 쿼리하지 않으려고 한 번에 읽는다.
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
