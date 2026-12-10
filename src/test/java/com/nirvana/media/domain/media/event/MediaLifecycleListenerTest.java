package com.nirvana.media.domain.media.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;

import com.nirvana.media.domain.media.service.MediaEventService;
import com.nirvana.internalauth.AccountType;
import com.nirvana.media.global.kafka.InvalidEventException;

import tools.jackson.databind.json.JsonMapper;

class MediaLifecycleListenerTest {

	private static final String EVENT_ID = "0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b";
	private static final String MEDIA_UUID = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d";
	private static final String OWNER_UUID = "11111111-2222-4333-8444-555555555555";
	private static final String ACTOR_UUID = "66666666-7777-4888-9999-000000000000";

	private MediaEventService mediaEventService;
	private MediaLifecycleListener listener;

	@BeforeEach
	void setUp() {
		mediaEventService = mock(MediaEventService.class);
		listener = new MediaLifecycleListener(JsonMapper.builder().build(), mediaEventService);
	}

	private static ConsumerRecord<String, String> record(String value) {
		return record("POST:" + OWNER_UUID, value);
	}

	private static ConsumerRecord<String, String> record(String key, String value) {
		return new ConsumerRecord<>("nirvana.media.media-lifecycle", 0, 7L, key, value);
	}

	private static String ownedBy(String ownerType, String actorType) {
		return validJson().replace("\"ownerType\":\"POST\"", "\"ownerType\":\"" + ownerType + "\"")
			.replace("\"actorType\":\"USER\"", "\"actorType\":\"" + actorType + "\"");
	}

	private static String json(String eventType, String mediaUuids, String actorUuid) {
		return """
			{"eventId":"%s","eventType":"%s","schemaVersion":1,"occurredAt":"2026-12-05T03:10:00Z",
			"producer":"community-service","traceparent":null,
			"payload":{"mediaUuids":%s,"ownerType":"POST","ownerUuid":"%s","actorUuid":%s,"actorType":"USER"}}
			""".formatted(EVENT_ID, eventType, mediaUuids, OWNER_UUID, actorUuid);
	}

	private static String validJson() {
		return json("MediaAttached", "[\"" + MEDIA_UUID + "\"]", "\"" + ACTOR_UUID + "\"");
	}

	@Test
	void MediaAttached_봉투를_받으면_계약대로_읽어_붙음_처리로_넘긴다() {
		listener.receive(record(validJson()));

		ArgumentCaptor<MediaLifecycleEvent> captor = ArgumentCaptor.forClass(MediaLifecycleEvent.class);
		verify(mediaEventService).attach(captor.capture());
		MediaLifecycleEvent event = captor.getValue();
		assertThat(event.eventId()).isEqualTo(UUID.fromString(EVENT_ID));
		assertThat(event.schemaVersion()).isEqualTo(1);
		assertThat(event.occurredAt()).isEqualTo(Instant.parse("2026-12-05T03:10:00Z"));
		assertThat(event.producer()).isEqualTo("community-service");
		assertThat(event.traceparent()).isNull();
		MediaLifecycleEvent.Payload payload = event.payload();
		assertThat(payload.mediaUuids()).containsExactly(UUID.fromString(MEDIA_UUID));
		assertThat(payload.ownerType()).isEqualTo(MediaOwnerType.POST);
		assertThat(payload.ownerUuid()).isEqualTo(UUID.fromString(OWNER_UUID));
		assertThat(payload.actorUuid()).isEqualTo(UUID.fromString(ACTOR_UUID));
		assertThat(payload.actorType()).isEqualTo(AccountType.USER);
	}

	@Test
	void producer가_없어도_처리한다() {
		listener.receive(record(validJson().replace("\"producer\":\"community-service\",", "")));

		verify(mediaEventService).attach(any());
	}

	@Test
	void 모르는_필드가_더_있어도_처리한다() {
		listener.receive(record(validJson().replace("{\"eventId\"", "{\"extra\":1,\"eventId\"")));

		verify(mediaEventService).attach(any());
	}

	private void assertInvalid(String value) {
		assertThatThrownBy(() -> listener.receive(record(value)))
			.isInstanceOf(InvalidEventException.class);
	}

	@Test
	void 깨진_JSON은_형식_오류로_던진다() {
		assertInvalid("{not json");

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 값이_없는_메시지는_형식_오류로_던진다() {
		assertInvalid(null);

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void UUID_형식이_틀리면_형식_오류로_던진다() {
		assertInvalid(json("MediaAttached", "[\"not-a-uuid\"]", "\"" + ACTOR_UUID + "\""));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 필수값이_없으면_형식_오류로_던진다() {
		List<String> invalid = List.of(
			json("MediaAttached", "[]", "\"" + ACTOR_UUID + "\""),
			json("MediaAttached", "[null]", "\"" + ACTOR_UUID + "\""),
			json("MediaAttached", "[\"" + MEDIA_UUID + "\"]", "null"),
			validJson().replace("\"eventId\":\"" + EVENT_ID + "\",", ""),
			validJson().replace("\"occurredAt\":\"2026-12-05T03:10:00Z\"", "\"occurredAt\":null"),
			validJson().replace("\"schemaVersion\":1,", ""),
			validJson().replace("\"ownerType\":\"POST\",", ""));

		invalid.forEach(this::assertInvalid);

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void schemaVersion이_1이_아니면_형식_오류로_던진다() {
		assertInvalid(validJson().replace("\"schemaVersion\":1", "\"schemaVersion\":2"));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void payload가_없으면_형식_오류로_던진다() {
		String value = validJson();
		assertInvalid(value.substring(0, value.indexOf(",\n\"payload\"")) + "}");
		assertInvalid(value.replaceAll("\"payload\":\\{.*}}", "\"payload\":null}"));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void actorType이_없거나_모르는_값이면_형식_오류로_던진다() {
		assertInvalid(validJson().replace(",\"actorType\":\"USER\"", ""));
		assertInvalid(validJson().replace("\"actorType\":\"USER\"", "\"actorType\":\"GUEST\""));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 허용되지_않은_ownerType은_형식_오류로_던진다() {
		assertInvalid(ownedBy("STAMP", "USER"));
		assertInvalid(ownedBy("post", "USER"));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 사찰_프로그램_파일을_USER가_바꾸면_형식_오류로_던진다() {
		List.of("TEMPLE", "PROGRAM").forEach(ownerType -> assertThatThrownBy(
			() -> listener.receive(record(ownerType + ":" + OWNER_UUID, ownedBy(ownerType, "USER"))))
			.isInstanceOf(InvalidEventException.class));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 사찰_프로그램_파일은_운영자_관리자가_바꾸면_처리한다() {
		listener.receive(record("TEMPLE:" + OWNER_UUID, ownedBy("TEMPLE", "OPERATOR")));
		listener.receive(record("PROGRAM:" + OWNER_UUID, ownedBy("PROGRAM", "ADMIN")));

		verify(mediaEventService, times(2)).attach(any());
	}

	@Test
	void 레코드_키가_payload_대상과_다르거나_없으면_형식_오류로_던진다() {
		List<String> keys = Arrays.asList(
			"POST:" + UUID.randomUUID(),
			"TEMPLE:" + OWNER_UUID,
			OWNER_UUID,
			null);

		keys.forEach(key -> assertThatThrownBy(() -> listener.receive(record(key, validJson())))
			.isInstanceOf(InvalidEventException.class));

		verifyNoInteractions(mediaEventService);
	}

	private static String detachedJson() {
		return json("MediaDetached", "[\"" + MEDIA_UUID + "\"]", "\"" + ACTOR_UUID + "\"");
	}

	@Test
	void MediaDetached를_받으면_빠짐_처리로_넘긴다() {
		listener.receive(record(detachedJson()));

		ArgumentCaptor<MediaLifecycleEvent> captor = ArgumentCaptor.forClass(MediaLifecycleEvent.class);
		verify(mediaEventService).detach(captor.capture());
		verify(mediaEventService, never()).attach(any());
		assertThat(captor.getValue().payload().mediaUuids()).containsExactly(UUID.fromString(MEDIA_UUID));
		assertThat(captor.getValue().payload().actorUuid()).isEqualTo(UUID.fromString(ACTOR_UUID));
	}

	@Test
	void 형식이_틀린_MediaDetached는_형식_오류로_던진다() {
		assertInvalid(json("MediaDetached", "[]", "\"" + ACTOR_UUID + "\""));
		assertInvalid(json("MediaDetached", "[\"" + MEDIA_UUID + "\"]", "null"));
		assertInvalid(detachedJson().replace(",\"actorType\":\"USER\"", ""));
		assertThatThrownBy(() -> listener.receive(record("POST:" + UUID.randomUUID(), detachedJson())))
			.isInstanceOf(InvalidEventException.class);

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void MediaDetached도_동시에_처리되어_키가_겹치면_조용히_끝낸다() {
		doThrow(new DataIntegrityViolationException("duplicate")).when(mediaEventService).detach(any());
		when(mediaEventService.isProcessed(UUID.fromString(EVENT_ID))).thenReturn(true);

		listener.receive(record(detachedJson()));

		verify(mediaEventService).detach(any());
	}

	@Test
	void 모르는_eventType은_payload가_없어도_무시한다() {
		String value = json("SomethingElse", "[]", "null");

		listener.receive(record(value.substring(0, value.indexOf(",\n\"payload\"")) + "}"));

		verifyNoInteractions(mediaEventService);
	}

	@Test
	void 같은_이벤트가_동시에_처리되어_키가_겹치면_조용히_끝낸다() {
		doThrow(new DataIntegrityViolationException("duplicate")).when(mediaEventService).attach(any());
		when(mediaEventService.isProcessed(UUID.fromString(EVENT_ID))).thenReturn(true);

		listener.receive(record(validJson()));

		verify(mediaEventService).attach(any());
	}

	@Test
	void 처리_기록이_없는_제약_위반은_던져서_재시도에_맡긴다() {
		doThrow(new DataIntegrityViolationException("other constraint")).when(mediaEventService).attach(any());
		when(mediaEventService.isProcessed(UUID.fromString(EVENT_ID))).thenReturn(false);

		assertThatThrownBy(() -> listener.receive(record(validJson())))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void 예상하지_못한_예외는_던져서_재시도에_맡긴다() {
		doThrow(new CannotAcquireLockException("db down")).when(mediaEventService).attach(any());

		assertThatThrownBy(() -> listener.receive(record(validJson())))
			.isInstanceOf(CannotAcquireLockException.class);
	}
}
