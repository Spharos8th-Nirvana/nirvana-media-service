package com.nirvana.media.global.storage;

import java.time.Instant;

// 업로드 URL과 만료 시각. 클라이언트는 만료 전에 이 URL로 PUT 한다. (MED-UPL-01)
public record PresignedUpload(
	String uploadUrl,
	Instant expiresAt
) {
}
