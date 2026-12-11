package com.nirvana.media.global.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

// 발송기가 이벤트를 보내고 결과를 상태로 남기는지, 실패가 다른 이벤트를 막지 않는지 확인한다. Kafka·Repository는 가짜(Mock)다. (MED-INT-02)
@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class OutboxEventDispatcherTest {

	private static final String TOPIC = "nirvana.media.operator-document-registration-result";
	private static final int PARTITION = 2;
	private static final long OFFSET = 41L;

	@Mock
	private OutboxEventRepository outboxEventRepository;
	@Mock
	private KafkaTemplate<String, String> kafkaTemplate;
	private OutboxEventDispatcher dispatcher;

	@BeforeEach
	void setUp() {
		dispatcher = new OutboxEventDispatcher(outboxEventRepository, kafkaTemplate, TOPIC);
	}

	@Test
	void aggregateUuid를_키로_본문을_그대로_보내고_PUBLISHED로_바꾼다() {
		OutboxEvent event = registered("{\"eventType\":\"OperatorDocumentRegistered\"}");
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		verify(kafkaTemplate).send(TOPIC, event.getAggregateUuid().toString(),
			"{\"eventType\":\"OperatorDocumentRegistered\"}");
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		assertThat(event.getPublishedAt()).isNotNull();
		verify(outboxEventRepository).save(event);
	}

	@Test
	void 등록_실패_이벤트도_같은_결과_토픽으로_보낸다() {
		OutboxEvent event = OutboxEvent.pending(UUID.randomUUID(), "MEDIA", UUID.randomUUID(),
			OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTRATION_FAILED, "{}", LocalDateTime.now());
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		verify(kafkaTemplate).send(TOPIC, event.getAggregateUuid().toString(), "{}");
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
	}

	@Test
	void 보내기에_실패하면_횟수를_올리고_다시_보낼_시각을_미루고_다음_이벤트는_보낸다() {
		OutboxEvent failing = registered("{\"n\":1}");
		OutboxEvent next = registered("{\"n\":2}");
		givenDue(failing, next);
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willReturn(CompletableFuture.failedFuture(new KafkaException("메시지가 너무 크다")));
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":2}"))).willReturn(sent());
		LocalDateTime before = failing.getNextAttemptAt();

		dispatcher.dispatch();

		assertThat(failing.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(failing.getAttemptCount()).isEqualTo(1);
		assertThat(failing.getNextAttemptAt()).isAfter(before).isAfter(LocalDateTime.now());
		assertThat(failing.getLastError()).contains("메시지가 너무 크다");
		assertThat(next.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
		verify(outboxEventRepository, times(2)).save(any());
	}

	@Test
	void Kafka에_닿지_못하면_시도_횟수를_올리지_않고_이번_실행을_멈춘다() {
		OutboxEvent first = registered("{\"n\":1}");
		OutboxEvent rest = registered("{\"n\":2}");
		givenDue(first, rest);
		given(kafkaTemplate.send(anyString(), anyString(), eq("{\"n\":1}")))
			.willReturn(CompletableFuture.failedFuture(new TimeoutException("2000 ms 동안 메타데이터를 받지 못했다")));
		LocalDateTime firstNextAttemptAt = first.getNextAttemptAt();

		dispatcher.dispatch();

		assertThat(first.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(first.getAttemptCount()).isZero();
		assertThat(first.getNextAttemptAt()).isEqualTo(firstNextAttemptAt);
		assertThat(first.getLastError()).isNull();
		verify(kafkaTemplate, never()).send(anyString(), anyString(), eq("{\"n\":2}"));
		verify(outboxEventRepository, never()).save(any());
	}

	@Test
	void 열_번째_실패에서_FAILED로_두고_ERROR로_남기고_payload는_남기지_않는다(CapturedOutput output) {
		OutboxEvent event = registered("{\"secret\":\"본문-값\"}");
		for (int attempt = 1; attempt < 9; attempt++) {
			event.recordFailure("실패", LocalDateTime.now().minusHours(1));
		}
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString()))
			.willReturn(CompletableFuture.failedFuture(new KafkaException("메시지가 너무 크다")));

		dispatcher.dispatch();
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
		assertThat(event.getAttemptCount()).isEqualTo(9);

		dispatcher.dispatch();
		assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
		assertThat(event.getAttemptCount()).isEqualTo(10);
		assertThat(output).contains("ERROR").contains("FAILED").contains("eventId=" + event.getEventId());
		assertThat(output).doesNotContain("본문-값");
	}

	@Test
	void 토픽이_정해지지_않은_이벤트_종류는_보내지_않고_실패로_남긴다() {
		OutboxEvent unknown = OutboxEvent.pending(UUID.randomUUID(), "MEDIA", UUID.randomUUID(), "SomethingElse",
			"{}", LocalDateTime.now());
		givenDue(unknown);

		dispatcher.dispatch();

		verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
		assertThat(unknown.getAttemptCount()).isEqualTo(1);
		assertThat(unknown.getLastError()).contains("SomethingElse");
		verify(outboxEventRepository).save(unknown);
	}

	@Test
	void 발송_로그에는_topic_partition_offset을_남기고_payload는_남기지_않는다(CapturedOutput output) {
		OutboxEvent event = registered("{\"secret\":\"본문-값\"}");
		givenDue(event);
		given(kafkaTemplate.send(anyString(), anyString(), anyString())).willReturn(sent());

		dispatcher.dispatch();

		assertThat(output).contains("eventId=" + event.getEventId(), "eventType=OperatorDocumentRegistered",
			"topic=" + TOPIC, "partition=" + PARTITION, "offset=" + OFFSET);
		assertThat(output).doesNotContain("본문-값");
	}

	@Test
	void 이벤트를_읽지_못해도_예외를_밖으로_던지지_않는다() {
		given(outboxEventRepository.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(any(),
			any(), any())).willThrow(new IllegalStateException("DB 연결 실패"));

		dispatcher.dispatch();

		verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
	}

	private void givenDue(OutboxEvent... events) {
		given(outboxEventRepository.findByStatusAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAscIdAsc(
			eq(OutboxStatus.PENDING), any(), any())).willReturn(List.of(events));
	}

	private static CompletableFuture<SendResult<String, String>> sent() {
		RecordMetadata metadata = new RecordMetadata(new TopicPartition(TOPIC, PARTITION), OFFSET, 0, 0L, 0, 0);
		return CompletableFuture.completedFuture(new SendResult<>(new ProducerRecord<>(TOPIC, "key", "value"),
			metadata));
	}

	private static OutboxEvent registered(String payload) {
		return OutboxEvent.pending(UUID.randomUUID(), "MEDIA", UUID.randomUUID(),
			OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED, payload, LocalDateTime.now());
	}
}
