package com.nirvana.media.domain.media.dto;

import java.time.LocalDateTime;
import java.util.UUID;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;

// 관리자에게 주는 파일 정보. 관리자 서버가 storageKey로 보기 URL을 서명한다. FILE은 mediaUrl이 null이다. (MED-GET-02)
public record AdminMediaInfoResponse(
	UUID mediaUuid,
	MediaType mediaType,
	String mimeType,
	String originalFileName,
	long fileSize,
	String storageKey,
	String mediaUrl,
	MediaStatus status,
	UUID createdBy,
	LocalDateTime createdAt
) {

	public static AdminMediaInfoResponse from(Media media) {
		return new AdminMediaInfoResponse(media.getUuid(), media.getMediaType(), media.getMimeType(),
			media.getOriginalFileName(), media.getFileSize(), media.getStorageKey(), media.getMediaUrl(),
			media.getStatus(), media.getCreatedBy(), media.getCreatedAt());
	}
}
