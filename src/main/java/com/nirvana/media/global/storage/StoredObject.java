package com.nirvana.media.global.storage;

// 저장소에 실제로 올라온 파일의 크기(바이트)와 형식(Content-Type). 업로드 요청 값과 비교할 때 쓴다. (MED-UPL-06)
public record StoredObject(
	long contentLength,
	String contentType
) {
}
