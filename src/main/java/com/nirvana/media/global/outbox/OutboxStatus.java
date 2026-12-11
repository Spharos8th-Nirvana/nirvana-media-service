package com.nirvana.media.global.outbox;

// 아웃박스 이벤트의 발송 상태. FAILED는 최대 횟수만큼 보내지 못해 더는 다시 보내지 않는 이벤트다.
public enum OutboxStatus {
	PENDING,
	PUBLISHED,
	FAILED
}
