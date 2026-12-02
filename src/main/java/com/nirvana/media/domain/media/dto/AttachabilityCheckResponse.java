package com.nirvana.media.domain.media.dto;

import java.util.List;
import java.util.UUID;

import com.nirvana.media.global.exception.ErrorCode;

// 연결 가능 여부 확인 결과. results는 요청 순서와 같고, 하나라도 실패하면 attachable은 false다. (MED-GET-04)
public record AttachabilityCheckResponse(
	boolean attachable,
	List<MediaAttachability> results
) {

	public static AttachabilityCheckResponse from(List<MediaAttachability> results) {
		boolean attachable = results.stream().allMatch(MediaAttachability::attachable);
		return new AttachabilityCheckResponse(attachable, results);
	}

	// 파일 하나의 결과. reason은 실패한 이유의 오류 코드 이름이고, 통과하면 null이다.
	public record MediaAttachability(
		UUID mediaUuid,
		boolean attachable,
		String reason
	) {

		public static MediaAttachability pass(UUID mediaUuid) {
			return new MediaAttachability(mediaUuid, true, null);
		}

		public static MediaAttachability fail(UUID mediaUuid, ErrorCode reason) {
			return new MediaAttachability(mediaUuid, false, reason.getCode());
		}
	}
}
