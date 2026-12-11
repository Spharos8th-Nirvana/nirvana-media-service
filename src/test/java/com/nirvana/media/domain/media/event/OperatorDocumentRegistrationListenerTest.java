package com.nirvana.media.domain.media.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import com.nirvana.media.domain.media.service.OperatorDocumentService;
import com.nirvana.media.global.kafka.InvalidEventException;

import tools.jackson.databind.json.JsonMapper;

class OperatorDocumentRegistrationListenerTest {

	private static final String EVENT_ID = "0b6f7a3e-2c1d-4e5f-8a9b-1c2d3e4f5a6b";
	private static final String APPLICATION_UUID = "11111111-2222-4333-8444-555555555555";
	private static final String OPERATOR_UUID = "66666666-7777-4888-9999-000000000000";
	private static final String FILE_UUID = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d";

	private OperatorDocumentService service;
	private OperatorDocumentRegistrationListener listener;

	@BeforeEach
	void setUp() {
		service = mock(OperatorDocumentService.class);
		listener = new OperatorDocumentRegistrationListener(JsonMapper.builder().build(), service);
	}

	private static ConsumerRecord<String, String> record(String key, String value) {
		return new ConsumerRecord<>("nirvana.auth.operator-document-registration-requested", 0, 3L, key, value);
	}

	private static final String DOCUMENT = """
		{"storageKey":"documents/%s.pdf","originalFileName":"사업자등록증.pdf","mimeType":"application/pdf",\
		"fileSize":123456}""".formatted(FILE_UUID);

	private static String json(String documents) {
		return """
			{"eventId":"%s","eventType":"OperatorDocumentRegistrationRequested","schemaVersion":1,
			"occurredAt":"2026-12-11T03:00:00Z","producer":"auth-service","traceparent":null,
			"payload":{"applicationUuid":"%s","operatorUuid":"%s","documents":%s}}
			""".formatted(EVENT_ID, APPLICATION_UUID, OPERATOR_UUID, documents);
	}

	private static String validJson() {
		return json("[" + DOCUMENT + "]");
	}

	private void assertInvalid(String value) {
		assertThatThrownBy(() -> listener.receive(record(APPLICATION_UUID, value)))
			.isInstanceOf(InvalidEventException.class);
	}

	@Test
	void 등록_요청을_계약대로_읽어_처리로_넘긴다() {
		listener.receive(record(APPLICATION_UUID, validJson()));

		ArgumentCaptor<OperatorDocumentRegistrationRequestedEvent> captor =
			ArgumentCaptor.forClass(OperatorDocumentRegistrationRequestedEvent.class);
		verify(service).register(captor.capture());
		OperatorDocumentRegistrationRequestedEvent.Payload payload = captor.getValue().payload();
		assertThat(captor.getValue().eventId()).isEqualTo(UUID.fromString(EVENT_ID));
		assertThat(payload.applicationUuid()).isEqualTo(UUID.fromString(APPLICATION_UUID));
		assertThat(payload.operatorUuid()).isEqualTo(UUID.fromString(OPERATOR_UUID));
		OperatorDocumentRegistrationRequestedEvent.Document document = payload.documents().get(0);
		assertThat(document.storageKey()).isEqualTo("documents/" + FILE_UUID + ".pdf");
		assertThat(document.originalFileName()).isEqualTo("사업자등록증.pdf");
		assertThat(document.mimeType()).isEqualTo("application/pdf");
		assertThat(document.fileSize()).isEqualTo(123456L);
		assertThat(document.extractMediaUuid()).isEqualTo(UUID.fromString(FILE_UUID));
	}

	@Test
	void 규칙_위반은_형식_오류가_아니라_처리로_넘긴다() {
		listener.receive(record(APPLICATION_UUID, validJson().replace("\"fileSize\":123456", "\"fileSize\":0")));
		listener.receive(record(APPLICATION_UUID, json("[]")));

		verify(service, times(2)).register(any());
	}

	@Test
	void 봉투나_필수값이_없으면_형식_오류로_던진다() {
		List<String> invalid = Arrays.asList(
			null,
			"{not json",
			validJson().replace("\"eventId\":\"" + EVENT_ID + "\",", ""),
			validJson().replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
			validJson().replace("\"occurredAt\":\"2026-12-11T03:00:00Z\"", "\"occurredAt\":null"),
			validJson().replace("\"applicationUuid\":\"" + APPLICATION_UUID + "\",", ""),
			validJson().replace("\"operatorUuid\":\"" + OPERATOR_UUID + "\",", ""),
			json("null"),
			json("[null]"),
			validJson().replace("\"mimeType\":\"application/pdf\",", ""),
			validJson().replace(",\"fileSize\":123456", ""),
			validJson().replace("\"originalFileName\":\"사업자등록증.pdf\",", ""),
			validJson().replaceAll("\"payload\":\\{.*}}", "\"payload\":null}"));

		invalid.forEach(this::assertInvalid);

		verifyNoInteractions(service);
	}

	@Test
	void 레코드_키가_applicationUuid와_다르거나_없으면_형식_오류로_던진다() {
		Arrays.asList(UUID.randomUUID().toString(), OPERATOR_UUID, null)
			.forEach(key -> assertThatThrownBy(() -> listener.receive(record(key, validJson())))
				.isInstanceOf(InvalidEventException.class));

		verifyNoInteractions(service);
	}

	@Test
	void 모르는_eventType은_무시한다() {
		listener.receive(record(APPLICATION_UUID, validJson().replace("OperatorDocumentRegistrationRequested", "Other")));

		verifyNoInteractions(service);
	}

	@Test
	void 같은_이벤트가_동시에_처리되어_키가_겹치면_조용히_끝낸다() {
		doThrow(new DataIntegrityViolationException("duplicate")).when(service).register(any());
		when(service.isProcessed(UUID.fromString(EVENT_ID))).thenReturn(true);

		listener.receive(record(APPLICATION_UUID, validJson()));

		verify(service).register(any());
	}

	@Test
	void 처리_기록이_없는_제약_위반은_던져서_재시도에_맡긴다() {
		doThrow(new DataIntegrityViolationException("uuid")).when(service).register(any());
		when(service.isProcessed(UUID.fromString(EVENT_ID))).thenReturn(false);

		assertThatThrownBy(() -> listener.receive(record(APPLICATION_UUID, validJson())))
			.isInstanceOf(DataIntegrityViolationException.class);
	}
}
