package com.nirvana.media.domain.media.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.dto.CompleteUploadResponse;
import com.nirvana.media.domain.media.dto.CreateUploadUrlsRequest;
import com.nirvana.media.domain.media.dto.UploadUrlResponse;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaMimeType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.auth.Requester;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;
import com.nirvana.media.global.storage.MediaStorage;
import com.nirvana.media.global.storage.PresignedUpload;
import com.nirvana.media.global.storage.StoredObject;

@Service
public class MediaService {

	private static final String STORAGE_KEY_PREFIX = "media/";

	private final MediaRepository mediaRepository;
	private final MediaWriter mediaWriter;
	private final MediaStorage mediaStorage;
	// 끝에 '/'가 있는 CDN 주소. 여기에 storageKey를 붙여 mediaUrl을 만든다. (MED-UPL-04, MED-NFR-01)
	private final String cdnBaseUrl;

	public MediaService(MediaRepository mediaRepository, MediaWriter mediaWriter, MediaStorage mediaStorage,
		@Value("${media.cdn-base-url}") String cdnBaseUrl) {
		this.mediaRepository = mediaRepository;
		this.mediaWriter = mediaWriter;
		this.mediaStorage = mediaStorage;
		this.cdnBaseUrl = cdnBaseUrl;
	}

	// 파일마다 UPLOADING 행 저장 → 업로드 URL 발급. 응답은 요청 순서와 같다. (MED-UPL-01, MED-UPL-02)
	// URL 발급은 S3에 요청하지 않고 서명만 계산하므로 트랜잭션 안에서 해도 DB 커넥션을 오래 붙잡지 않는다.
	@Transactional
	public List<UploadUrlResponse> createUploadUrls(Requester requester, CreateUploadUrlsRequest request) {
		return request.files().stream()
			.map(file -> createUploadUrl(requester.accountUuid(), file))
			.toList();
	}

	// 저장 경로는 media/{uuid}.{확장자}, 주소는 CDN 주소 + 저장 경로다. 원래 파일명은 넣지 않는다. (MED-UPL-04, MED-NFR-03)
	// 올린 사람은 요청 본문이 아니라 인증된 요청자 UUID다. (MED-UPL-05)
	private UploadUrlResponse createUploadUrl(UUID uploaderUuid, CreateUploadUrlsRequest.UploadFile file) {
		MediaMimeType mimeType = getMimeType(file.mimeType());
		UUID uuid = UUID.randomUUID();
		String storageKey = STORAGE_KEY_PREFIX + uuid + "." + mimeType.getExtension();
		Media media = mediaRepository.save(Media.create(uuid, mimeType.getMediaType(), mimeType.getValue(),
			file.originalFileName(), cdnBaseUrl + storageKey, storageKey, file.fileSize(), uploaderUuid));

		PresignedUpload upload = mediaStorage.createUploadUrl(storageKey, media.getMimeType(), media.getFileSize());
		return UploadUrlResponse.of(media, upload);
	}

	// 파일 조회 → 올린 사람 확인 → (이미 완료면 그대로 응답) → 저장소(S3)에 올라온 파일 확인 → 형식·크기 확인 → UPLOADING에서 TEMP로. (MED-UPL-06)
	// 이 메서드에는 트랜잭션을 걸지 않는다. S3 확인(네트워크 요청) 동안 DB 커넥션을 붙잡지 않으려고 상태 변경만 MediaWriter에서 한다.
	// 검증에 실패해도 S3 파일은 지우지 않고 행도 UPLOADING 그대로 둔다. 정리 배치가 지운다(MED-DEL-02).
	public CompleteUploadResponse completeUpload(Requester requester, UUID mediaUuid) {
		Media media = getMedia(mediaUuid);
		media.validateCompletableBy(requester.accountUuid());
		if (media.isUploadCompleted()) {
			return CompleteUploadResponse.from(media);
		}
		StoredObject storedObject = getStoredObject(media.getStorageKey());
		media.validateUploadedFile(storedObject.contentLength(), storedObject.contentType());

		Media completed = mediaWriter.completeUpload(mediaUuid, requester.accountUuid());
		return CompleteUploadResponse.from(completed);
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

	// 단건 조회: 업로드 완료 확인에서 쓴다. 없는 파일과 삭제 표시된 파일은 같은 404다. (MED-GET-02)
	private Media getMedia(UUID mediaUuid) {
		return mediaRepository.findByUuid(mediaUuid)
			.filter(media -> !media.isDeleted())
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
	}

	// 단건 조회: 저장소에 실제로 올라온 파일의 크기·형식을 읽는다. 아직 올리지 않았으면 409다. (MED-UPL-06)
	private StoredObject getStoredObject(String storageKey) {
		return mediaStorage.findObject(storageKey)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_UPLOADED));
	}

	// 요청 DTO가 허용 형식만 통과시키므로 보통은 여기서 실패하지 않는다. (MED-UPL-03)
	private MediaMimeType getMimeType(String mimeType) {
		return MediaMimeType.find(mimeType)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_TYPE_NOT_ALLOWED));
	}
}
