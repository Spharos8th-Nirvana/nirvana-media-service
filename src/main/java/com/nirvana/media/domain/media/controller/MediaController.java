package com.nirvana.media.domain.media.controller;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.domain.media.dto.RegisterMediaRequest;
import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.auth.AccountType;
import com.nirvana.media.global.auth.CurrentRequester;
import com.nirvana.media.global.auth.Requester;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;
import com.nirvana.media.global.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

// 파일 정보 저장 API. 올린 사람은 Gateway 인증 헤더의 요청자로 정한다. (MED-UPL-05)
@Tag(name = "미디어 업로드", description = "프론트가 S3에 올린 파일의 정보 저장")
@RestController
@RequiredArgsConstructor
public class MediaController {

	// 업로드는 USER(게시글·리뷰)와 OPERATOR(사찰·프로그램·스탬프)만 한다. (요구사항 Media 2장 역할과 권한)
	private static final Set<AccountType> UPLOADER_TYPES = EnumSet.of(AccountType.USER, AccountType.OPERATOR);

	private final MediaService mediaService;

	@Operation(summary = "파일 정보 저장",
		description = "프론트가 S3에 media/{uuid}.{확장자}로 올린 파일 1~10개의 저장 경로·원래 파일명·형식·크기를 받아 TEMP로 저장한다. "
			+ "JPEG·PNG·WebP만, 파일당 10MB 이하, 확장자는 형식과 맞아야 한다. 저장 경로의 uuid가 파일 uuid가 된다. "
			+ "이미 저장된 uuid가 하나라도 있으면 아무것도 저장하지 않고 409 MEDIA_ALREADY_EXISTS. S3와 대조하지 않는다. "
			+ "응답 순서는 요청 순서와 같다. USER, OPERATOR만 호출 가능, 아니면 403. 인증 헤더가 없거나 틀리면 401. "
			+ "(MED-UPL-01 ~ MED-UPL-05)")
	@PostMapping("/api/v1/media")
	public ResponseEntity<ApiResponse<List<RegisterMediaResponse>>> registerMedia(
		@Parameter(hidden = true) @CurrentRequester Requester requester,
		@Valid @RequestBody RegisterMediaRequest request) {
		validateUploader(requester);
		List<RegisterMediaResponse> response = mediaService.registerMedia(requester, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
	}

	// 역할 확인은 Service에 오기 전에 한다. 업로드 API만 쓰므로 인터셉터 대신 여기서 확인한다.
	private static void validateUploader(Requester requester) {
		if (!UPLOADER_TYPES.contains(requester.accountType())) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
	}
}
