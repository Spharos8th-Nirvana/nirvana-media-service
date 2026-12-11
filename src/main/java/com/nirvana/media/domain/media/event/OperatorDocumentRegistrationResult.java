package com.nirvana.media.domain.media.event;

import java.util.List;
import java.util.UUID;

// Auth에 보내는 운영자 증빙 파일 등록 결과 payload. 아웃박스로 기록한다. (#51)
public final class OperatorDocumentRegistrationResult {

	// 아웃박스 aggregateType. Kafka 키는 applicationUuid다.
	public static final String AGGREGATE_TYPE = "OPERATOR_APPLICATION";

	private OperatorDocumentRegistrationResult() {
	}

	// INVALID_DOCUMENT: 개수·경로·형식·크기·파일명 규칙 위반, MEDIA_ALREADY_EXISTS: uuid가 다른 파일과 겹침
	public enum ReasonCode {
		INVALID_DOCUMENT,
		MEDIA_ALREADY_EXISTS
	}

	// fileUuids는 요청의 documents 순서다.
	public record Registered(UUID applicationUuid, UUID operatorUuid, List<UUID> fileUuids) {
	}

	public record Failed(UUID applicationUuid, UUID operatorUuid, ReasonCode reasonCode) {
	}
}
