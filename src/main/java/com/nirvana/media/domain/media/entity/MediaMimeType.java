package com.nirvana.media.domain.media.entity;

import java.util.Arrays;
import java.util.Optional;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 받을 수 있는 파일 형식(MIME)과 그 형식의 파일 종류·저장 확장자. 초기 구현은 JPEG·PNG·WebP 이미지만 받는다. (MED-UPL-03)
// 저장 경로의 확장자는 원래 파일명이 아니라 이 값으로 정한다. (MED-UPL-04)
@Getter
@RequiredArgsConstructor
public enum MediaMimeType {

	JPEG("image/jpeg", "jpg", MediaType.IMAGE),
	PNG("image/png", "png", MediaType.IMAGE),
	WEBP("image/webp", "webp", MediaType.IMAGE);

	private final String value;
	private final String extension;
	private final MediaType mediaType;

	// 단건 조회: MIME 문자열에 맞는 형식을 찾는다. 허용하지 않는 형식(SVG, HTML 등)이면 빈 값이다.
	public static Optional<MediaMimeType> find(String value) {
		return Arrays.stream(values())
			.filter(mimeType -> mimeType.value.equals(value))
			.findFirst();
	}
}
