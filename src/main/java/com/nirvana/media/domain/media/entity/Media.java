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

	// 비공개 파일(FILE)은 공개 주소가 없어 null이다.
	@Column(updatable = false, length = 500)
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
		String storageKey, long fileSize, MediaStatus status, UUID uploaderUuid) {
		this.uuid = uuid;
		this.mediaType = mediaType;
		this.mimeType = mimeType;
		this.originalFileName = originalFileName;
		this.mediaUrl = mediaUrl;
		this.storageKey = storageKey;
		this.fileSize = fileSize;
		this.status = status;
		this.deleted = false;
		recordCreator(uploaderUuid);
	}

	// 프론트가 S3에 올린 파일 정보를 TEMP로 저장한다. uuid는 storageKey의 파일 이름에서 온다. (MED-UPL-04)
	// uploaderUuid는 요청 본문 값이 아니라 인증된 요청자 UUID여야 한다. (MED-UPL-05)
	public static Media create(UUID uuid, MediaType mediaType, String mimeType, String originalFileName,
		String mediaUrl, String storageKey, long fileSize, UUID uploaderUuid) {
		return new Media(uuid, mediaType, mimeType, originalFileName, mediaUrl, storageKey, fileSize, MediaStatus.TEMP,
			uploaderUuid);
	}

	// 운영자 가입 증빙 파일을 공개 주소 없이 ATTACHED로 저장한다. 소유자는 운영자다. (#51)
	public static Media createPrivateFile(UUID uuid, String mimeType, String originalFileName, String storageKey,
		long fileSize, UUID operatorUuid) {
		return new Media(uuid, MediaType.FILE, mimeType, originalFileName, null, storageKey, fileSize,
			MediaStatus.ATTACHED, operatorUuid);
	}

	// 공개 API·연결·붙음/빠짐 이벤트가 다루지 않는 비공개 파일인지 본다.
	public boolean isPrivateFile() {
		return mediaType == MediaType.FILE;
	}

	// 같은 사람이 같은 경로로 저장한, 삭제되지 않은 파일인지 본다. 파일 정보 저장을 다시 보냈는지 가릴 때 쓴다.
	public boolean isSameUpload(String storageKey, UUID uploaderUuid) {
		return !deleted && this.storageKey.equals(storageKey) && Objects.equals(getCreatedBy(), uploaderUuid);
	}

	// MediaAttached를 받아 TEMP 파일을 ATTACHED로 바꾼다. (MED-ATT-01, 상태 흐름 ③)
	// 이미 ATTACHED면 그대로 둔다(MED-ATT-03). 빠짐 처리 뒤 다시 온 이벤트도 이 경우라 삭제 확인보다 먼저 본다.
	public void attach(UUID actorUuid) {
		if (status == MediaStatus.ATTACHED) {
			return;
		}
		if (deleted) {
			throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
		}
		this.status = MediaStatus.ATTACHED;
		recordModifier(actorUuid);
	}

	// 글·사찰에 붙일 수 있는지 확인해 실패 이유를 돌려준다. 붙일 수 있으면 빈 값이다. (MED-GET-04)
	// 비공개 파일은 있다는 것도 알리지 않으려고 없는 파일과 같게 본다.
	public Optional<ErrorCode> findAttachFailure(UUID userUuid) {
		if (deleted || isPrivateFile()) {
			return Optional.of(ErrorCode.MEDIA_NOT_FOUND);
		}
		if (!Objects.equals(getCreatedBy(), userUuid)) {
			return Optional.of(ErrorCode.MEDIA_NOT_OWNED);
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
