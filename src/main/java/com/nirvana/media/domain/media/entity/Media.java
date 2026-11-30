package com.nirvana.media.domain.media.entity;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import com.nirvana.media.global.entity.BaseAuditEntity;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 파일 자체의 메타데이터. 어디에 어떤 순서로 붙었는지는 각 도메인의 연결 테이블이 가진다.
// createdAt, updatedAt은 BaseTimeEntity가, createdBy, updatedBy는 이 Entity가 BaseAuditEntity에 넘겨 채운다.
// @DynamicUpdate: 바뀐 컬럼만 UPDATE한다. 붙음(status)과 빠짐(deleted) 이벤트가 동시에 와도 서로의 값을 덮어쓰지 않는다.
@Getter
@Entity
@DynamicUpdate
@Table(name = "media")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Media extends BaseAuditEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// 밖에 보여 주는 식별자. 저장 경로(storageKey)의 파일 이름으로도 쓴다. (MED-UPL-04)
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(nullable = false, updatable = false, length = 36)
	private UUID uuid;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private MediaType mediaType;

	@Column(nullable = false, updatable = false, length = 100)
	private String mimeType;

	// 개인정보가 들어 있을 수 있어 주소에 넣지 않는다. (MED-NFR-03)
	@Column(nullable = false, updatable = false, length = 255)
	private String originalFileName;

	@Column(nullable = false, updatable = false, length = 500)
	private String mediaUrl;

	@Column(nullable = false, updatable = false, length = 500)
	private String storageKey;

	// 바이트 단위
	@Column(nullable = false, updatable = false)
	private long fileSize;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private MediaStatus status;

	@Column(nullable = false)
	private boolean deleted;

	private Media(UUID uuid, MediaType mediaType, String mimeType, String originalFileName, String mediaUrl,
		String storageKey, long fileSize, UUID uploaderUuid) {
		this.uuid = uuid;
		this.mediaType = mediaType;
		this.mimeType = mimeType;
		this.originalFileName = originalFileName;
		this.mediaUrl = mediaUrl;
		this.storageKey = storageKey;
		this.fileSize = fileSize;
		this.status = MediaStatus.UPLOADING;
		this.deleted = false;
		recordCreator(uploaderUuid);
	}

	// 업로드 URL을 발급할 때 파일 행을 UPLOADING으로 만든다. (MED-UPL-01)
	// storageKey와 mediaUrl은 uuid로 정한 값을 받아 저장만 한다(MED-UPL-04). 그래서 uuid도 밖에서 받는다.
	// uploaderUuid는 요청 본문 값이 아니라 인증된 요청자 UUID여야 한다. (MED-UPL-05)
	public static Media create(UUID uuid, MediaType mediaType, String mimeType, String originalFileName,
		String mediaUrl, String storageKey, long fileSize, UUID uploaderUuid) {
		return new Media(uuid, mediaType, mimeType, originalFileName, mediaUrl, storageKey, fileSize, uploaderUuid);
	}

	// 업로드 완료 확인을 시작하기 전에, 요청자가 올린 파일인지 확인한다. (MED-UPL-06)
	// 저장소(S3) 확인 전에 불러 남의 파일에는 S3 요청을 보내지 않는다.
	public void validateCompletableBy(UUID requesterUuid) {
		if (!Objects.equals(getCreatedBy(), requesterUuid)) {
			throw new BusinessException(ErrorCode.MEDIA_NOT_OWNED);
		}
	}

	// 업로드 완료 확인을 이미 통과한 파일(TEMP, ATTACHED)인지 본다.
	public boolean isUploadCompleted() {
		return status != MediaStatus.UPLOADING;
	}

	// 저장소에 실제로 올라온 파일이 발급 요청과 같은 형식·크기인지 확인한다. (MED-UPL-03, MED-NFR-02)
	// MIME 형식은 대소문자를 구분하지 않는다. 저장소가 형식을 주지 않으면(null) 다른 형식으로 본다.
	public void validateUploadedFile(long actualFileSize, String actualMimeType) {
		if (!mimeType.equalsIgnoreCase(actualMimeType)) {
			throw new BusinessException(ErrorCode.MEDIA_TYPE_NOT_ALLOWED);
		}
		if (fileSize != actualFileSize) {
			throw new BusinessException(ErrorCode.MEDIA_SIZE_MISMATCH);
		}
	}

	// 업로드 완료를 확인한 파일을 UPLOADING에서 TEMP로 바꾼다. (MED-UPL-06, 상태 흐름 ②)
	// S3 존재·크기·형식 검증은 부르는 쪽이 먼저 끝낸다. 삭제 표시된 파일은 없는 것으로 본다(MED-GET-02).
	// 이미 완료된 파일이면 그대로 둔다: 응답을 못 받은 클라이언트가 다시 보내도 같은 결과여야 한다.
	public void completeUpload(UUID uploaderUuid) {
		if (deleted) {
			throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
		}
		if (isUploadCompleted()) {
			return;
		}
		this.status = MediaStatus.TEMP;
		recordModifier(uploaderUuid);
	}

	// MediaAttached를 받아 TEMP 파일을 ATTACHED로 바꾼다. (MED-ATT-01, 상태 흐름 ③)
	// 이미 ATTACHED면 그대로 둔다: 같은 이벤트를 두 번 받아도 결과가 같아야 한다(MED-ATT-03).
	// 빠짐 처리 뒤(ATTACHED, deleted) 다시 온 이벤트도 이 경우라서 삭제 확인보다 먼저 본다.
	// 삭제된 파일과 업로드가 끝나지 않은 파일은 붙이지 않는다(5장 삭제 정책, MED-UPL-06).
	public void attach(UUID actorUuid) {
		if (status == MediaStatus.ATTACHED) {
			return;
		}
		if (deleted) {
			throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
		}
		if (status != MediaStatus.TEMP) {
			throw new BusinessException(ErrorCode.MEDIA_NOT_UPLOADED);
		}
		this.status = MediaStatus.ATTACHED;
		recordModifier(actorUuid);
	}

	// 글·사찰에 붙일 수 있는지 확인해 실패 이유를 돌려준다. 붙일 수 있으면 빈 값이다. (MED-GET-04)
	// TEMP는 업로드 완료 확인(S3 확인)을 통과한 상태라 여기서 S3를 다시 보지 않는다.
	public Optional<ErrorCode> findAttachFailure(UUID userUuid) {
		if (deleted) {
			return Optional.of(ErrorCode.MEDIA_NOT_FOUND);
		}
		if (!Objects.equals(getCreatedBy(), userUuid)) {
			return Optional.of(ErrorCode.MEDIA_NOT_OWNED);
		}
		if (status == MediaStatus.UPLOADING) {
			return Optional.of(ErrorCode.MEDIA_NOT_UPLOADED);
		}
		if (status == MediaStatus.ATTACHED) {
			return Optional.of(ErrorCode.MEDIA_ALREADY_ATTACHED);
		}
		return Optional.empty();
	}

	// 행을 지우지 않고 삭제 표시만 한다. 상태(status)는 바꾸지 않는다. (MED-DEL-01, MED-DEL-05, 상태 흐름 ⑤)
	// 삭제 시각은 updatedAt으로 남는다. 이미 삭제된 파일은 그대로 두어 같은 결과로 끝난다(MED-DEL-01, MED-ATT-03).
	public void markDeleted(UUID actorUuid) {
		if (deleted) {
			return;
		}
		this.deleted = true;
		recordModifier(actorUuid);
	}
}
