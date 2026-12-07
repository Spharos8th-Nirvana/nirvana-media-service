package com.nirvana.media.domain.media.controller;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.RequireAccountType;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.domain.media.dto.RegisterMediaRequest;
import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.media.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 파일 정보 저장 API. 로그인한 모든 계정이 쓸 수 있다(ADMIN은 공지 이미지). 올린 사람은 Gateway 인증 헤더의 요청자로 정한다. (MED-UPL-05)
@Tag(name = "미디어 업로드", description = "프론트가 S3에 올린 파일의 정보 저장")
@RequireAccountType({AccountType.USER, AccountType.OPERATOR, AccountType.ADMIN})
@RestController
@RequiredArgsConstructor
public class MediaController {

	private final MediaService mediaService;

	@Operation(summary = "파일 정보 저장",
		description = "프론트가 S3에 media/{uuid}.{확장자}로 올린 파일 1~10개의 저장 경로·원래 파일명·형식·크기를 받아 TEMP로 저장한다. "
			+ "JPEG·PNG·WebP만, 파일당 10MB 이하, 확장자는 형식과 맞아야 한다(image/jpeg는 jpg만). 저장 경로의 uuid가 파일 uuid가 된다. "
			+ "본인이 같은 경로로 이미 저장한 파일은 그대로 돌려준다(다시 보내도 같은 결과). "
			+ "같은 uuid가 남의 파일·다른 경로·삭제된 파일이면 아무것도 저장하지 않고 409 MEDIA_ALREADY_EXISTS. S3와 대조하지 않는다. "
			+ "응답 순서는 요청 순서와 같다. 로그인한 모든 계정(USER, OPERATOR, ADMIN)이 호출할 수 있다. 인증 헤더가 없거나 틀리면 401. "
			+ "(MED-UPL-01 ~ MED-UPL-05)")
	// 공통 응답 클래스 ApiResponse와 이름이 같아 Swagger 애너테이션은 전체 이름으로 쓴다.
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "저장 성공")
	@PostMapping("/api/v1/media")
	public ResponseEntity<ApiResponse<List<RegisterMediaResponse>>> registerMedia(
		@Parameter(hidden = true) @LoginAccount CurrentAccount account,
		@Valid @RequestBody RegisterMediaRequest request) {
		List<RegisterMediaResponse> response = mediaService.registerMedia(account, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
	}
}
