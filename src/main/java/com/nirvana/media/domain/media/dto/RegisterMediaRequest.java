package com.nirvana.media.domain.media.dto;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.nirvana.media.domain.media.entity.MediaMimeType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 프론트가 S3에 올린 파일들의 정보. 한 요청에 1~10개. (MED-UPL-02)
// 올린 사람 값은 받지 않는다. 올린 사람은 Gateway 헤더의 요청자 정보에서 온다. (MED-UPL-05)
public record RegisterMediaRequest(

	@NotEmpty(message = "저장할 파일을 하나 이상 입력해주세요.")
	@Size(max = RegisterMediaRequest.MAX_FILE_COUNT, message = "한 번에 최대 10개까지 저장할 수 있습니다.")
	List<@NotNull(message = "파일 정보를 입력해주세요.") @Valid MediaFile> files
) {

	public static final int MAX_FILE_COUNT = 10;

	// 빈 값은 다른 검사가 알려 주므로 여기서는 빼고 센다.
	@AssertTrue(message = "같은 저장 경로를 두 번 보낼 수 없습니다.")
	public boolean isStorageKeysUnique() {
		if (files == null) {
			return true;
		}
		List<String> storageKeys = files.stream()
			.filter(Objects::nonNull)
			.map(MediaFile::storageKey)
			.filter(Objects::nonNull)
			.toList();
		return new HashSet<>(storageKeys).size() == storageKeys.size();
	}

	// 파일 하나의 저장 경로·원래 파일명·형식·크기. (MED-UPL-03, MED-UPL-04)
	public record MediaFile(

		@NotBlank(message = "저장 경로를 입력해주세요.")
		@Pattern(regexp = MediaFile.STORAGE_KEY_REGEX,
			message = "저장 경로는 media/{UUID}.{jpg|jpeg|png|webp} 형식이어야 합니다.")
		String storageKey,

		// 길이 제한은 media.originalFileName 컬럼(VARCHAR(255))과 같다.
		@NotBlank(message = "원래 파일명을 입력해주세요.")
		@Size(max = 255, message = "파일명은 255자 이내로 입력해주세요.")
		String originalFileName,

		@NotBlank(message = "파일 형식을 입력해주세요.")
		String mimeType,

		@NotNull(message = "파일 크기를 입력해주세요.")
		@Min(value = 1, message = "파일 크기는 1바이트 이상이어야 합니다.")
		@Max(value = MediaFile.MAX_FILE_SIZE_BYTES, message = "파일은 10MB 이하만 업로드할 수 있습니다.")
		Long fileSize
	) {

		public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;
		private static final String STORAGE_KEY_PREFIX = "media/";
		// UUID는 소문자 표준 형식만 받는다. 대소문자만 다른 두 경로가 같은 파일 uuid가 되지 않게 한다.
		static final String STORAGE_KEY_REGEX =
			"^media/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|jpeg|png|webp)$";
		private static final java.util.regex.Pattern STORAGE_KEY_PATTERN =
			java.util.regex.Pattern.compile(STORAGE_KEY_REGEX);

		// 빈 값은 @NotBlank가 알려 주므로 여기서는 통과시킨다.
		@AssertTrue(message = "JPEG, PNG, WebP 이미지만 업로드할 수 있습니다.")
		public boolean isMimeTypeAllowed() {
			return mimeType == null || mimeType.isBlank() || MediaMimeType.find(mimeType).isPresent();
		}

		// 경로 형식이나 파일 형식이 틀리면 다른 검사가 알려 주므로 여기서는 통과시킨다.
		@AssertTrue(message = "저장 경로의 확장자가 파일 형식과 맞지 않습니다.")
		public boolean isExtensionMatchingMimeType() {
			if (storageKey == null || !STORAGE_KEY_PATTERN.matcher(storageKey).matches()) {
				return true;
			}
			return MediaMimeType.find(mimeType)
				.map(type -> type.supportsExtension(extractExtension()))
				.orElse(true);
		}

		// 저장 경로 파일 이름의 uuid. 이 값을 파일 uuid로 쓴다. 형식 검사를 통과한 뒤에만 부른다. (MED-UPL-04)
		public UUID extractMediaUuid() {
			return UUID.fromString(storageKey.substring(STORAGE_KEY_PREFIX.length(), storageKey.lastIndexOf('.')));
		}

		private String extractExtension() {
			return storageKey.substring(storageKey.lastIndexOf('.') + 1);
		}
	}
}
