package com.nirvana.media.domain.media.dto;

import java.time.Instant;
import java.util.UUID;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.global.storage.PresignedUpload;

// 파일 하나의 업로드 URL 발급 결과. 클라이언트는 expiresAt 전에 uploadUrl로 PUT 한다. (MED-UPL-01)
// 내부 id와 저장 경로(storageKey)는 주지 않는다.
public record UploadUrlResponse(
	UUID mediaUuid,
	String mediaUrl,
	String uploadUrl,
	Instant expiresAt
) {

	public static UploadUrlResponse of(Media media, PresignedUpload upload) {
		return new UploadUrlResponse(media.getUuid(), media.getMediaUrl(), upload.uploadUrl(), upload.expiresAt());
	}
}
