package com.nirvana.media.domain.media.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.nirvana.internalauth.AccountType;

// media-lifecycle 토픽 메시지. 팀 공통 봉투 안에 payload가 들고, 연결·해제는 eventType으로 나뉜다. (MED-INT-02)
public record MediaLifecycleEvent(
	UUID eventId,
	String eventType,
	Integer schemaVersion,
	Instant occurredAt,
	String producer,
	String traceparent,
	Payload payload
) {

	public static final String MEDIA_ATTACHED = "MediaAttached";
	public static final String MEDIA_DETACHED = "MediaDetached";
	public static final int SUPPORTED_SCHEMA_VERSION = 1;

	// ownerType·actorType이 정한 값 밖이면 JSON 읽기에서 실패해 형식 오류가 된다.
	public record Payload(
		List<UUID> mediaUuids,
		MediaOwnerType ownerType,
		UUID ownerUuid,
		UUID actorUuid,
		AccountType actorType
	) {

		private boolean hasRequiredFields() {
			return mediaUuids != null && !mediaUuids.isEmpty() && mediaUuids.stream().allMatch(Objects::nonNull)
				&& ownerType != null
				&& ownerUuid != null
				&& actorUuid != null
				&& actorType != null
				&& ownerType.allows(actorType);
		}

		private String recordKey() {
			return ownerType + ":" + ownerUuid;
		}
	}

	public boolean isAttached() {
		return MEDIA_ATTACHED.equals(eventType);
	}

	public boolean isDetached() {
		return MEDIA_DETACHED.equals(eventType);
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

	// 레코드 키 {ownerType}:{ownerUuid}가 payload의 대상과 같은지 본다. (K-09)
	public boolean isKeyedBy(String recordKey) {
		return payload.recordKey().equals(recordKey);
	}
}
