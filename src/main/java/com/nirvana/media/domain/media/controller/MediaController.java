package com.nirvana.media.domain.media.controller;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.domain.media.dto.CompleteUploadResponse;
import com.nirvana.media.domain.media.dto.CreateUploadUrlsRequest;
import com.nirvana.media.domain.media.dto.UploadUrlResponse;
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

// 파일 업로드 API. 올린 사람은 Gateway 인증 헤더의 요청자로 정한다. (MED-UPL-05)
@Tag(name = "미디어 업로드", description = "업로드 URL 발급, 업로드 완료 확인")
@RestController
@RequiredArgsConstructor
public class MediaController {

	// 업로드는 USER(게시글·리뷰)와 OPERATOR(사찰·프로그램·스탬프)만 한다. (요구사항 Media 2장 역할과 권한)
	private static final Set<AccountType> UPLOADER_TYPES = EnumSet.of(AccountType.USER, AccountType.OPERATOR);

	private final MediaService mediaService;

	@Operation(summary = "업로드 URL 발급",
		description = "파일 1~10개의 형식·원래 파일명·크기를 받아 파일마다 S3에 직접 올릴 업로드 URL(Presigned PUT)을 발급한다. "
			+ "JPEG·PNG·WebP만, 파일당 10MB 이하. 업로드할 때 발급 요청과 같은 Content-Type과 크기로 PUT 해야 한다. "
			+ "응답 순서는 요청 순서와 같다. USER, OPERATOR만 호출 가능, 아니면 403. 인증 헤더가 없거나 틀리면 401. "
			+ "(MED-UPL-01 ~ MED-UPL-05)")
	@PostMapping("/api/v1/media/upload-urls")
	public ResponseEntity<ApiResponse<List<UploadUrlResponse>>> createUploadUrls(
		@Parameter(hidden = true) @CurrentRequester Requester requester,
		@Valid @RequestBody CreateUploadUrlsRequest request) {
		validateUploader(requester);
		List<UploadUrlResponse> response = mediaService.createUploadUrls(requester, request);
		return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
	}

	@Operation(summary = "업로드 완료 확인",
		description = "업로드 URL로 S3에 올린 뒤 호출한다. 저장소에 파일이 있는지, 발급 요청과 형식·크기가 같은지 확인하고 "
			+ "파일 상태를 UPLOADING에서 TEMP로 바꾼다. TEMP가 되어야 글·사찰 등에 붙일 수 있다. "
			+ "없거나 삭제된 파일 404, 남이 올린 파일 403 MEDIA_NOT_OWNED, 이미 완료된 파일 409 MEDIA_ALREADY_UPLOADED, "
			+ "아직 올리지 않은 파일 409 MEDIA_NOT_UPLOADED, 형식이 다르면 400 MEDIA_TYPE_NOT_ALLOWED, "
			+ "크기가 다르면 400 MEDIA_SIZE_MISMATCH. 실패해도 파일 상태는 그대로다. "
			+ "USER, OPERATOR만 호출 가능, 아니면 403. 인증 헤더가 없거나 틀리면 401. (MED-UPL-03, MED-UPL-06, MED-NFR-02)")
	@PostMapping("/api/v1/media/{mediaUuid}/complete")
	public ResponseEntity<ApiResponse<CompleteUploadResponse>> completeUpload(
		@Parameter(hidden = true) @CurrentRequester Requester requester,
		@PathVariable UUID mediaUuid) {
		validateUploader(requester);
		CompleteUploadResponse response = mediaService.completeUpload(requester, mediaUuid);
		return ResponseEntity.ok(ApiResponse.success(response));
	}

	// 역할 확인은 Service에 오기 전에 한다. 업로드 API만 쓰므로 인터셉터 대신 여기서 확인한다.
	private static void validateUploader(Requester requester) {
		if (!UPLOADER_TYPES.contains(requester.accountType())) {
			throw new BusinessException(ErrorCode.FORBIDDEN);
		}
	}
}
