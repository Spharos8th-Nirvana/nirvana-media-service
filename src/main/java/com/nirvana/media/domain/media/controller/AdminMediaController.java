package com.nirvana.media.domain.media.controller;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.RequireAccountType;
import com.nirvana.media.domain.media.dto.AdminMediaInfoResponse;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

// 관리자용 파일 정보 조회 API. ADMIN인지는 공통 인증 필터가 Service 호출 전에 확인한다. (MED-GET-02)
@Tag(name = "미디어 관리 (관리자)", description = "관리자의 파일 정보 조회. ADMIN만 호출 가능")
@RequireAccountType(AccountType.ADMIN)
@RestController
@RequestMapping("/api/v1/admin/media")
@RequiredArgsConstructor
public class AdminMediaController {

	private final MediaService mediaService;

	@Operation(summary = "파일 정보 조회 (MED-GET-02)",
		description = "mediaUuid로 파일의 형식, 원래 파일명, 크기, storageKey, mediaUrl, 상태, 올린 사람, 올린 시각을 돌려준다. "
			+ "IMAGE·FILE 모두 조회하며 FILE(운영자 증빙)은 mediaUrl이 null이다. 관리자 서버는 storageKey로 보기 URL을 서명한다. "
			+ "없거나 삭제된 파일은 404 MEDIA_NOT_FOUND, mediaUuid 형식이 틀리면 400 INVALID_REQUEST. "
			+ "ADMIN만 호출 가능, 아니면 403. 인증 헤더가 없거나 틀리면 401.")
	@GetMapping("/{mediaUuid}")
	public ResponseEntity<ApiResponse<AdminMediaInfoResponse>> getMediaInfo(@PathVariable UUID mediaUuid) {
		AdminMediaInfoResponse response = mediaService.getAdminMediaInfo(mediaUuid);
		return ResponseEntity.ok(ApiResponse.success(response));
	}
}
