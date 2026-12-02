package com.nirvana.media.domain.media.dto;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 연결 가능 여부 확인 요청. Gateway 헤더가 없는 내부 호출이라 사용자 UUID를 본문으로 받는다. (MED-GET-04, MED-INT-01)
public record AttachabilityCheckRequest(

	@NotNull(message = "사용자 UUID를 입력해주세요.")
	UUID userUuid,

	@NotEmpty(message = "확인할 파일을 하나 이상 입력해주세요.")
	@Size(max = AttachabilityCheckRequest.MAX_MEDIA_COUNT, message = "한 번에 최대 50개까지 확인할 수 있습니다.")
	List<@NotNull(message = "파일 UUID를 입력해주세요.") UUID> mediaUuids
) {

	public static final int MAX_MEDIA_COUNT = 50;

	// 빈 목록은 @NotEmpty가 알려 주므로 여기서는 통과시킨다.
	@AssertTrue(message = "같은 파일 UUID를 두 번 보낼 수 없습니다.")
	public boolean isMediaUuidsUnique() {
		return mediaUuids == null || new HashSet<>(mediaUuids).size() == mediaUuids.size();
	}
}
