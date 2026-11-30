package com.nirvana.media.global.kafka;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 처리를 끝낸 이벤트 기록. 같은 eventId를 다시 받으면 처리하지 않는다. (MED-INT-02, MED-ATT-03)
@Getter
@Entity
@Table(name = "processedEvents")
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProcessedEvent {

	@Id
	@JdbcTypeCode(SqlTypes.CHAR)
	@Column(length = 36)
	private UUID eventId;

	@Column(nullable = false, updatable = false, length = 80)
	private String eventType;

	@CreatedDate
	@Column(nullable = false, updatable = false)
	private LocalDateTime processedAt;

	private ProcessedEvent(UUID eventId, String eventType) {
		this.eventId = eventId;
		this.eventType = eventType;
	}

	public static ProcessedEvent of(UUID eventId, String eventType) {
		return new ProcessedEvent(eventId, eventType);
	}
}
