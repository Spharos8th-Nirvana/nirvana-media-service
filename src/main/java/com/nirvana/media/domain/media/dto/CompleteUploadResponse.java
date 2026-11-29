package com.nirvana.media.domain.media.dto;

import java.util.UUID;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;

// 업로드 완료 확인 결과. 성공하면 status는 TEMP다. (MED-UPL-06)
// 내부 id와 저장 경로(storageKey)는 주지 않는다.
public record CompleteUploadResponse(
	UUID mediaUuid,
	String mediaUrl,
	MediaStatus status
) {

	public static CompleteUploadResponse from(Media media) {
		return new CompleteUploadResponse(media.getUuid(), media.getMediaUrl(), media.getStatus());
	}
}
