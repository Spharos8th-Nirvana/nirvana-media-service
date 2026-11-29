package com.nirvana.media.domain.media.dto;

import java.util.List;

import com.nirvana.media.domain.media.entity.MediaMimeType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 업로드할 파일 목록. 한 요청에 1~10개. (MED-UPL-01, MED-UPL-02)
// 올린 사람 값은 받지 않는다. 올린 사람은 Gateway 헤더의 요청자 정보에서 온다. (MED-UPL-05)
public record CreateUploadUrlsRequest(

	@NotEmpty(message = "업로드할 파일을 하나 이상 입력해주세요.")
	@Size(max = CreateUploadUrlsRequest.MAX_FILE_COUNT, message = "한 번에 최대 10개까지 업로드할 수 있습니다.")
	List<@NotNull(message = "파일 정보를 입력해주세요.") @Valid UploadFile> files
) {

	public static final int MAX_FILE_COUNT = 10;

	// 파일 하나의 형식·원래 파일명·크기. (MED-UPL-03)
	public record UploadFile(

		@NotBlank(message = "파일 형식을 입력해주세요.")
		String mimeType,

		// 길이 제한은 media.originalFileName 컬럼(VARCHAR(255))과 같다.
		@NotBlank(message = "원래 파일명을 입력해주세요.")
		@Size(max = 255, message = "파일명은 255자 이내로 입력해주세요.")
		String originalFileName,

		@NotNull(message = "파일 크기를 입력해주세요.")
		@Min(value = 1, message = "파일 크기는 1바이트 이상이어야 합니다.")
		@Max(value = UploadFile.MAX_FILE_SIZE_BYTES, message = "파일은 10MB 이하만 업로드할 수 있습니다.")
		Long fileSize
	) {

		public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;

		// 빈 값은 @NotBlank가 알려 주므로 여기서는 통과시킨다.
		@AssertTrue(message = "JPEG, PNG, WebP 이미지만 업로드할 수 있습니다.")
		public boolean isMimeTypeAllowed() {
			return mimeType == null || mimeType.isBlank() || MediaMimeType.find(mimeType).isPresent();
		}
	}
}
