package com.nirvana.media.domain.media.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

// media-lifecycle 토픽 메시지. 연결(MediaAttached)과 해제(MediaDetached)가 같은 모양이고 eventType으로 나뉜다. (MED-INT-02)
public record MediaLifecycleEvent(
	UUID eventId,
	String eventType,
	List<UUID> mediaUuids,
	String ownerType,
	UUID ownerUuid,
	UUID actorUuid,
	Instant occurredAt
) {

	public static final String MEDIA_ATTACHED = "MediaAttached";

	public boolean isAttached() {
		return MEDIA_ATTACHED.equals(eventType);
	}

	// 계약에 정한 값이 모두 있는지 본다. 하나라도 없으면 처리하지 않고 버린다.
	public boolean hasRequiredFields() {
		return eventId != null
			&& eventType != null && !eventType.isBlank()
			&& mediaUuids != null && !mediaUuids.isEmpty() && mediaUuids.stream().allMatch(Objects::nonNull)
			&& ownerType != null && !ownerType.isBlank()
			&& ownerUuid != null
			&& actorUuid != null
			&& occurredAt != null;
	}
}
