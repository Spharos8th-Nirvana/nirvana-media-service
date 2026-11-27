package com.nirvana.media.domain.media.entity;

// 파일 상태. 삭제는 상태가 아니라 별도 표시(deleted)로 남긴다. (요구사항 Media 5장 "파일 상태 흐름")
public enum MediaStatus {

	UPLOADING,
	TEMP,
	ATTACHED
}
