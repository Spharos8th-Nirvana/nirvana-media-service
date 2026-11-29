package com.nirvana.media.domain.media.service;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

@Service
public class MediaService {

	private static final String STORAGE_KEY_PREFIX = "media/";

	private final MediaRepository mediaRepository;
	private final MediaStorage mediaStorage;
	// 끝에 '/'가 있는 CDN 주소. 여기에 storageKey를 붙여 mediaUrl을 만든다. (MED-UPL-04, MED-NFR-01)
	private final String cdnBaseUrl;

	public MediaService(MediaRepository mediaRepository, MediaStorage mediaStorage,
		@Value("${media.cdn-base-url}") String cdnBaseUrl) {
		this.mediaRepository = mediaRepository;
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

	// 요청 DTO가 허용 형식만 통과시키므로 보통은 여기서 실패하지 않는다. (MED-UPL-03)
	private MediaMimeType getMimeType(String mimeType) {
		return MediaMimeType.find(mimeType)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_TYPE_NOT_ALLOWED));
	}
}
