package com.nirvana.media.global.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.util.backoff.ExponentialBackOff;

import tools.jackson.databind.json.JsonMapper;

class KafkaErrorHandlerConfigTest {

	private ConsumerRecordRecoverer deadLetter;
	private DefaultErrorHandler errorHandler;
	private final ConsumerRecord<String, String> record =
		new ConsumerRecord<>("nirvana.media.media-lifecycle", 2, 7L, "POST:owner", "{\"eventId\":\"e1\",\"eventType\":\"MediaAttached\"}");

	@BeforeEach
	void setUp() {
		deadLetter = mock(ConsumerRecordRecoverer.class);
		errorHandler = KafkaErrorHandlerConfig.errorHandler(deadLetter, JsonMapper.builder().build());
	}

	private void fail(Exception cause) {
		errorHandler.handleRemaining(new ListenerExecutionFailedException("listener failed", cause),
			List.of(record), mock(Consumer.class), mock(MessageListenerContainer.class));
	}

	@Test
	void 형식_오류는_재시도하지_않고_바로_DLT로_보낸다() {
		fail(new InvalidEventException("invalid"));

		verify(deadLetter).accept(same(record), any());
	}

	@Test
	void 일시_오류는_바로_DLT로_보내지_않고_다시_시도한다() {
		// 다시 받도록 오프셋을 되돌리라는 신호로 예외를 던진다.
		assertThatThrownBy(() -> fail(new CannotAcquireLockException("db down")))
			.hasMessageContaining("Record in retry");

		verify(deadLetter, never()).accept(any(), any());
	}

	@Test
	void 일시_오류는_1초부터_2배씩_최대_60초_간격으로_10분까지_재시도한다() {
		ExponentialBackOff backOff = KafkaErrorHandlerConfig.retryBackOff();

		assertThat(backOff.getInitialInterval()).isEqualTo(1_000L);
		assertThat(backOff.getMultiplier()).isEqualTo(2.0);
		assertThat(backOff.getMaxInterval()).isEqualTo(60_000L);
		assertThat(backOff.getMaxElapsedTime()).isEqualTo(600_000L);
	}

	@Test
	void 값이_JSON이_아니어도_DLT로_보낸다() {
		ConsumerRecord<String, String> broken = new ConsumerRecord<>("nirvana.media.media-lifecycle", 0, 1L, null, "{not json");

		errorHandler.handleRemaining(new ListenerExecutionFailedException("listener failed",
				new InvalidEventException("invalid")),
			List.of(broken), mock(Consumer.class), mock(MessageListenerContainer.class));

		verify(deadLetter).accept(same(broken), any());
	}
}
