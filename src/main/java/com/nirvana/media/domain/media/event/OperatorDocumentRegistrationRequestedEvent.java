package com.nirvana.media.domain.media.event;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

import com.nirvana.media.domain.media.dto.RegisterMediaRequest.MediaFile;

// Auth가 보내는 운영자 가입 증빙 파일 등록 요청. 팀 공통 봉투 안에 payload가 든다. 레코드 키는 applicationUuid다. (#51)
public record OperatorDocumentRegistrationRequestedEvent(
	UUID eventId,
	String eventType,
	Integer schemaVersion,
	Instant occurredAt,
	String producer,
	String traceparent,
	Payload payload
) {

	public static final String EVENT_TYPE = "OperatorDocumentRegistrationRequested";
	public static final int SUPPORTED_SCHEMA_VERSION = 1;

	public record Payload(UUID applicationUuid, UUID operatorUuid, List<Document> documents) {

		static final int MIN_DOCUMENT_COUNT = 1;
		static final int MAX_DOCUMENT_COUNT = 5;

		private boolean hasRequiredFields() {
			return applicationUuid != null && operatorUuid != null && documents != null
				&& documents.stream().allMatch(document -> document != null && document.hasRequiredFields());
		}

		// 개수, 파일마다의 규칙, 요청 안의 경로 중복을 본다. 하나라도 틀리면 아무것도 저장하지 않는다.
		public boolean hasValidDocuments() {
			return documents.size() >= MIN_DOCUMENT_COUNT && documents.size() <= MAX_DOCUMENT_COUNT
				&& documents.stream().allMatch(Document::isValid)
				&& new HashSet<>(documents.stream().map(Document::storageKey).toList()).size() == documents.size();
		}
	}

	public record Document(String storageKey, String originalFileName, String mimeType, Long fileSize) {

		static final int MAX_ORIGINAL_FILE_NAME_LENGTH = 255;
		private static final String STORAGE_KEY_PREFIX = "documents/";
		// 공개 이미지(media/)와 경로를 나눈다. uuid는 소문자 표준 형식만 받는다.
		private static final Pattern STORAGE_KEY_PATTERN = Pattern.compile(
			"^documents/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(pdf|jpg|png)$");
		private static final Map<String, String> MIME_TYPE_BY_EXTENSION = Map.of(
			"pdf", "application/pdf",
			"jpg", "image/jpeg",
			"png", "image/png");

		private boolean hasRequiredFields() {
			return storageKey != null && originalFileName != null && mimeType != null && fileSize != null;
		}

		// 경로 형식, 확장자와 형식, 크기(1바이트~10MB), 파일명 길이를 본다. S3와 대조하지 않는다.
		boolean isValid() {
			return STORAGE_KEY_PATTERN.matcher(storageKey).matches()
				&& mimeType.equals(MIME_TYPE_BY_EXTENSION.get(extractExtension()))
				&& fileSize >= 1 && fileSize <= MediaFile.MAX_FILE_SIZE_BYTES
				&& !originalFileName.isBlank() && originalFileName.length() <= MAX_ORIGINAL_FILE_NAME_LENGTH;
		}

		// 저장 경로 파일 이름의 uuid. 이 값을 파일 uuid로 쓴다. isValid()를 통과한 뒤에만 부른다.
		public UUID extractMediaUuid() {
			return UUID.fromString(storageKey.substring(STORAGE_KEY_PREFIX.length(), storageKey.lastIndexOf('.')));
		}

		private String extractExtension() {
			return storageKey.substring(storageKey.lastIndexOf('.') + 1);
		}
	}

	public boolean isRegistrationRequested() {
		return EVENT_TYPE.equals(eventType);
	}

	// 봉투의 필수값이 있고 읽을 수 있는 버전인지 본다.
	public boolean hasValidEnvelope() {
		return eventId != null
			&& eventType != null && !eventType.isBlank()
			&& Objects.equals(schemaVersion, SUPPORTED_SCHEMA_VERSION)
			&& occurredAt != null;
	}

	public boolean hasValidPayload() {
		return payload != null && payload.hasRequiredFields();
	}

	// 레코드 키가 payload의 applicationUuid와 같은지 본다. (K-09)
	public boolean isKeyedBy(String recordKey) {
		return payload.applicationUuid().toString().equals(recordKey);
	}
}
