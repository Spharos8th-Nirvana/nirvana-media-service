package com.nirvana.media.domain.media.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 서버끼리만 부르는 내부 API. /internal은 Gateway에 열지 않는다. 서비스 간 인증은 팀 결정 후 추가한다. (MED-INT-01)
@Tag(name = "미디어 내부 API", description = "도메인 서비스가 저장 전에 부르는 서버 간 API")
@RestController
@RequiredArgsConstructor
public class InternalMediaController {

	private final MediaService mediaService;

	@Operation(summary = "연결 가능 여부 확인",
		description = "글·사찰 등을 저장하기 전에 사용자 UUID와 파일 UUID 1~50개(중복 불가)를 보내면 "
			+ "파일마다 붙일 수 있는지 요청 순서대로 돌려준다. 하나라도 실패하면 attachable은 false이고 도메인은 저장하지 않는다. "
			+ "실패 이유: 없거나 삭제됨 MEDIA_NOT_FOUND, 남이 올림 MEDIA_NOT_OWNED, 업로드 미완료(UPLOADING) MEDIA_NOT_UPLOADED, "
			+ "이미 연결됨(ATTACHED) MEDIA_ALREADY_ATTACHED. 파일 상태는 바꾸지 않는다. "
			+ "글 수정 때는 새로 추가한 파일만 보낸다. (MED-GET-04, MED-GET-05, MED-INT-01)")
	@PostMapping("/internal/v1/media/attachability-checks")
	public ResponseEntity<ApiResponse<AttachabilityCheckResponse>> checkAttachability(
		@Valid @RequestBody AttachabilityCheckRequest request) {
		AttachabilityCheckResponse response = mediaService.checkAttachability(request);
		return ResponseEntity.ok(ApiResponse.success(response));
	}
}
