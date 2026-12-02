package com.nirvana.media.domain.media.dto;

import java.util.UUID;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;

// 저장한 파일 하나의 결과. status는 TEMP다. 내부 id는 주지 않는다. (MED-UPL-01)
public record RegisterMediaResponse(
	UUID mediaUuid,
	String mediaUrl,
	MediaStatus status
) {

	public static RegisterMediaResponse from(Media media) {
		return new RegisterMediaResponse(media.getUuid(), media.getMediaUrl(), media.getStatus());
	}
}
