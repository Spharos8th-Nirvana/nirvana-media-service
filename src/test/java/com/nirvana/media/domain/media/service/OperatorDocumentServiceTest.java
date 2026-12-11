package com.nirvana.media.domain.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationRequestedEvent;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationRequestedEvent.Document;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationResult;
import com.nirvana.media.domain.media.event.OperatorDocumentRegistrationResult.ReasonCode;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.kafka.ProcessedEvent;
import com.nirvana.media.global.kafka.ProcessedEventRepository;
import com.nirvana.media.global.outbox.OutboxEventRecorder;

class OperatorDocumentServiceTest {

	private static final long TEN_MB = 10L * 1024 * 1024;

	private MediaRepository mediaRepository;
	private ProcessedEventRepository processedEventRepository;
	private OutboxEventRecorder outboxEventRecorder;
	private OperatorDocumentService service;
	private final UUID applicationUuid = UUID.randomUUID();
	private final UUID operatorUuid = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		mediaRepository = mock(MediaRepository.class);
		processedEventRepository = mock(ProcessedEventRepository.class);
		outboxEventRecorder = mock(OutboxEventRecorder.class);
		service = new OperatorDocumentService(mediaRepository, processedEventRepository, outboxEventRecorder);
	}

	private static Document pdf(UUID uuid) {
		return new Document("documents/" + uuid + ".pdf", "사업자등록증.pdf", "application/pdf", 123456L);
	}

	private OperatorDocumentRegistrationRequestedEvent event(List<Document> documents) {
		return new OperatorDocumentRegistrationRequestedEvent(UUID.randomUUID(),
			OperatorDocumentRegistrationRequestedEvent.EVENT_TYPE, 1, Instant.parse("2026-12-11T03:00:00Z"),
			"auth-service", null,
			new OperatorDocumentRegistrationRequestedEvent.Payload(applicationUuid, operatorUuid, documents));
	}

	private Object recorded(String eventType) {
		ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
		verify(outboxEventRecorder).record(eq(OperatorDocumentRegistrationResult.AGGREGATE_TYPE), eq(applicationUuid),
			eq(eventType), payload.capture());
		return payload.getValue();
	}

	private void assertFailedWithoutSaving(ReasonCode reasonCode) {
		verify(mediaRepository, never()).saveAllAndFlush(anyList());
		assertThat(recorded(OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTRATION_FAILED))
			.isEqualTo(new OperatorDocumentRegistrationResult.Failed(applicationUuid, operatorUuid, reasonCode));
	}

	@SuppressWarnings("unchecked")
	private List<Media> saved() {
		ArgumentCaptor<List<Media>> captor = ArgumentCaptor.forClass(List.class);
		verify(mediaRepository).saveAllAndFlush(captor.capture());
		return captor.getValue();
	}

	@Test
	void 파일을_비공개로_저장하고_Registered를_요청_순서대로_기록한다() {
		UUID first = UUID.randomUUID(), second = UUID.randomUUID();
		Document image = new Document("documents/" + second + ".jpg", "a.jpg", "image/jpeg", TEN_MB);
		OperatorDocumentRegistrationRequestedEvent event = event(List.of(pdf(first), image));

		service.register(event);

		List<Media> saved = saved();
		assertThat(saved).extracting(Media::getUuid).containsExactly(first, second);
		Media media = saved.get(0);
		assertThat(media.getMediaType()).isEqualTo(MediaType.FILE);
		assertThat(media.getMediaUrl()).isNull();
		assertThat(media.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(media.getCreatedBy()).isEqualTo(operatorUuid);
		assertThat(media.getStorageKey()).isEqualTo("documents/" + first + ".pdf");
		assertThat(media.getMimeType()).isEqualTo("application/pdf");
		assertThat(media.getOriginalFileName()).isEqualTo("사업자등록증.pdf");
		assertThat(media.getFileSize()).isEqualTo(123456L);
		assertThat(recorded(OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED)).isEqualTo(
			new OperatorDocumentRegistrationResult.Registered(applicationUuid, operatorUuid, List.of(first, second)));
		ArgumentCaptor<ProcessedEvent> processed = ArgumentCaptor.forClass(ProcessedEvent.class);
		verify(processedEventRepository).saveAndFlush(processed.capture());
		assertThat(processed.getValue().getEventId()).isEqualTo(event.eventId());
	}

	@Test
	void 이미_처리한_eventId면_아무것도_하지_않는다() {
		given(processedEventRepository.existsById(any())).willReturn(true);

		service.register(event(List.of(pdf(UUID.randomUUID()))));

		verifyNoInteractions(mediaRepository, outboxEventRecorder);
		verify(processedEventRepository, never()).saveAndFlush(any());
	}

	private void assertInvalid(List<Document> documents) {
		setUp();
		service.register(event(documents));
		assertFailedWithoutSaving(ReasonCode.INVALID_DOCUMENT);
	}

	private void assertInvalid(Function<UUID, Document> document) {
		assertInvalid(List.of(document.apply(UUID.randomUUID())));
	}

	@Test
	void 개수가_1에서_5개_밖이면_저장하지_않고_INVALID_DOCUMENT다() {
		assertInvalid(List.of());
		List<Document> six = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			six.add(pdf(UUID.randomUUID()));
		}
		assertInvalid(six);
	}

	@Test
	void 파일_규칙을_하나라도_어기면_저장하지_않고_INVALID_DOCUMENT다() {
		assertInvalid(uuid -> new Document("media/" + uuid + ".pdf", "a.pdf", "application/pdf", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid.toString().toUpperCase() + ".pdf", "a.pdf",
			"application/pdf", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".webp", "a.webp", "image/webp", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".pdf", "a.pdf", "image/png", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".jpg", "a.jpg", "image/png", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".pdf", "a.pdf", "application/pdf", 0L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".pdf", "a.pdf", "application/pdf", TEN_MB + 1));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".pdf", "a".repeat(256), "application/pdf", 1L));
		assertInvalid(uuid -> new Document("documents/" + uuid + ".pdf", " ", "application/pdf", 1L));
	}

	@Test
	void 하나만_어겨도_나머지까지_저장하지_않는다() {
		UUID bad = UUID.randomUUID();
		assertInvalid(List.of(pdf(UUID.randomUUID()),
			new Document("documents/" + bad + ".pdf", "a.pdf", "application/pdf", 0L)));
	}

	@Test
	void 같은_경로를_두_번_보내면_INVALID_DOCUMENT다() {
		UUID uuid = UUID.randomUUID();
		assertInvalid(List.of(pdf(uuid), pdf(uuid)));
	}

	@Test
	void uuid가_남의_파일과_겹치면_저장하지_않고_MEDIA_ALREADY_EXISTS다() {
		UUID uuid = UUID.randomUUID(), fresh = UUID.randomUUID();
		given(mediaRepository.findAllByUuidIn(anyList())).willReturn(List.of(
			Media.createPrivateFile(uuid, "application/pdf", "a.pdf", "documents/" + uuid + ".pdf", 1L,
				UUID.randomUUID())));

		service.register(event(List.of(pdf(fresh), pdf(uuid))));

		assertFailedWithoutSaving(ReasonCode.MEDIA_ALREADY_EXISTS);
	}

	@Test
	void uuid가_다른_경로의_파일과_겹치면_MEDIA_ALREADY_EXISTS다() {
		UUID uuid = UUID.randomUUID();
		given(mediaRepository.findAllByUuidIn(anyList())).willReturn(List.of(
			Media.create(uuid, MediaType.IMAGE, "image/png", "a.png", "https://cdn/x", "media/" + uuid + ".png", 1L,
				operatorUuid)));

		service.register(event(List.of(pdf(uuid))));

		assertFailedWithoutSaving(ReasonCode.MEDIA_ALREADY_EXISTS);
	}

	@Test
	void 같은_운영자_같은_경로로_다시_오면_저장하지_않고_Registered를_다시_기록한다() {
		UUID uuid = UUID.randomUUID();
		given(mediaRepository.findAllByUuidIn(anyList())).willReturn(List.of(
			Media.createPrivateFile(uuid, "application/pdf", "사업자등록증.pdf", "documents/" + uuid + ".pdf", 123456L,
				operatorUuid)));

		service.register(event(List.of(pdf(uuid))));

		verify(mediaRepository, never()).saveAllAndFlush(anyList());
		assertThat(recorded(OutboxEventRecorder.OPERATOR_DOCUMENT_REGISTERED)).isEqualTo(
			new OperatorDocumentRegistrationResult.Registered(applicationUuid, operatorUuid, List.of(uuid)));
	}
}
