package com.nirvana.media.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;

// 아웃박스 이벤트의 상태 규칙(발송 성공, 실패 시 2^n초 재시도·최대 300초·10번째 FAILED, 오류 길이)을 확인한다. (MED-INT-02)
class OutboxEventTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 11, 12, 0);
	private static final UUID AGGREGATE_UUID = UUID.randomUUID();

	@Test
	void 새_이벤트는_바로_보낼_수_있는_PENDING이고_키는_대상_UUID다() {
		OutboxEvent event = pendingEvent();

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getAttemptCount()).isZero();
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW);
		assertThat(event.messageKey()).isEqualTo(AGGREGATE_UUID.toString());
	}

	@Test
	void 보내면_PUBLISHED와_보낸_시각을_남긴다() {
		OutboxEvent event = pendingEvent();

		event.markPublished(NOW.plusSeconds(3));

		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getPublishedAt()).isEqualTo(NOW.plusSeconds(3));
	}

	@Test
	void 실패하면_횟수를_올리고_2의_실패횟수_제곱_초_뒤로_미룬다() {
		OutboxEvent event = pendingEvent();

		event.recordFailure("첫 실패", NOW);
		assertThat(event.getAttemptCount()).isEqualTo(1);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(2));

		event.recordFailure("두 번째 실패", NOW);
		assertThat(event.getAttemptCount()).isEqualTo(2);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(4));
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getLastError()).isEqualTo("두 번째 실패");
	}

	@Test
	void 다시_보낼_때까지_기다리는_시간은_300초를_넘지_않는다() {
		OutboxEvent event = pendingEvent();

		for (int attempt = 1; attempt <= 8; attempt++) {
			event.recordFailure("실패", NOW);
		}
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(256));

		event.recordFailure("아홉 번째 실패", NOW);
		assertThat(event.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(300));
	}

	@Test
	void 열_번째_실패에서_FAILED다() {
		OutboxEvent event = pendingEvent();

		for (int attempt = 1; attempt < OutboxEvent.MAX_ATTEMPTS; attempt++) {
			event.recordFailure("실패", NOW);
		}
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);

		event.recordFailure("마지막 실패", NOW);
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
		assertThat(event.getAttemptCount()).isEqualTo(10);
	}

	@Test
	void 오류_내용은_500자까지만_남긴다() {
		OutboxEvent event = pendingEvent();

		event.recordFailure("가".repeat(600), NOW);

		assertThat(event.getLastError()).hasSize(500);
	}

	private static OutboxEvent pendingEvent() {
		return OutboxEvent.pending(UUID.randomUUID(), "MEDIA", AGGREGATE_UUID,
			OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED, "{}", NOW);
	}
}
