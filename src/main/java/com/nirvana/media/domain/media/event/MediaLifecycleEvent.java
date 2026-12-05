package com.nirvana.media.domain.media.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.nirvana.media.global.auth.AccountType;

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
	public static final int SUPPORTED_SCHEMA_VERSION = 1;

	// actorType은 USER·OPERATOR·ADMIN 밖의 값이면 JSON 읽기에서 실패해 버려진다.
	public record Payload(
		List<UUID> mediaUuids,
		String ownerType,
		UUID ownerUuid,
		UUID actorUuid,
		AccountType actorType
	) {

		private boolean hasRequiredFields() {
			return mediaUuids != null && !mediaUuids.isEmpty() && mediaUuids.stream().allMatch(Objects::nonNull)
				&& ownerType != null && !ownerType.isBlank()
				&& ownerUuid != null
				&& actorUuid != null
				&& actorType != null;
		}
	}

	public boolean isAttached() {
		return MEDIA_ATTACHED.equals(eventType);
	}

	// 계약에 정한 값이 모두 있고 읽을 수 있는 버전인지 본다. 아니면 처리하지 않고 버린다.
	public boolean hasRequiredFields() {
		return eventId != null
			&& eventType != null && !eventType.isBlank()
			&& Objects.equals(schemaVersion, SUPPORTED_SCHEMA_VERSION)
			&& occurredAt != null
			&& payload != null && payload.hasRequiredFields();
	}
}
