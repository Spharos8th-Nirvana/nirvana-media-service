package com.nirvana.media.domain.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.event.MediaLifecycleEvent;
import com.nirvana.media.domain.media.event.MediaOwnerType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.internalauth.AccountType;
import com.nirvana.media.global.kafka.ProcessedEvent;
import com.nirvana.media.global.kafka.ProcessedEventRepository;

class MediaEventServiceTest {

	private MediaRepository mediaRepository;
	private ProcessedEventRepository processedEventRepository;
	private MediaEventService service;
	private final UUID uploader = UUID.randomUUID();
	private final UUID actor = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		mediaRepository = mock(MediaRepository.class);
		processedEventRepository = mock(ProcessedEventRepository.class);
		service = new MediaEventService(mediaRepository, processedEventRepository);
	}

	private Media temp(UUID uuid) {
		return Media.create(uuid, MediaType.IMAGE, "image/png", "a.png", "https://cdn/k", "k", 1L, uploader);
	}

	private MediaLifecycleEvent attached(UUID eventId, List<UUID> mediaUuids) {
		return event(eventId, MediaLifecycleEvent.MEDIA_ATTACHED, mediaUuids);
	}

	private MediaLifecycleEvent detached(UUID eventId, List<UUID> mediaUuids) {
		return event(eventId, MediaLifecycleEvent.MEDIA_DETACHED, mediaUuids);
	}

	private MediaLifecycleEvent event(UUID eventId, String eventType, List<UUID> mediaUuids) {
		return new MediaLifecycleEvent(eventId, eventType, 1,
			Instant.parse("2026-11-30T12:00:00Z"), "community-service", null,
			new MediaLifecycleEvent.Payload(mediaUuids, MediaOwnerType.POST, UUID.randomUUID(), actor, AccountType.USER));
	}

	@Test
	void TEMP_파일을_ATTACHED로_바꾸고_처리_기록을_남긴다() {
		UUID eventId = UUID.randomUUID();
		UUID first = UUID.randomUUID(), second = UUID.randomUUID();
		Media firstMedia = temp(first), secondMedia = temp(second);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(firstMedia, secondMedia));

		service.attach(attached(eventId, List.of(first, second)));

		assertThat(firstMedia.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(secondMedia.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(firstMedia.getUpdatedBy()).isEqualTo(actor);
		ArgumentCaptor<ProcessedEvent> saved = ArgumentCaptor.forClass(ProcessedEvent.class);
		verify(processedEventRepository).saveAndFlush(saved.capture());
		assertThat(saved.getValue().getEventId()).isEqualTo(eventId);
		assertThat(saved.getValue().getEventType()).isEqualTo("MediaAttached");
	}

	@Test
	void 이미_처리한_이벤트면_파일을_조회하지도_바꾸지도_않는다() {
		UUID eventId = UUID.randomUUID();
		given(processedEventRepository.existsById(eventId)).willReturn(true);

		service.attach(attached(eventId, List.of(UUID.randomUUID())));

		verify(mediaRepository, never()).findAllByUuidIn(any());
		verify(processedEventRepository, never()).saveAndFlush(any());
	}

	@Test
	void 없는_파일과_삭제된_파일은_건너뛰고_나머지는_붙인다() {
		UUID ok = UUID.randomUUID(), missing = UUID.randomUUID(), deleted = UUID.randomUUID();
		Media okMedia = temp(ok), deletedMedia = temp(deleted);
		deletedMedia.markDeleted(uploader);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(deletedMedia, okMedia));

		service.attach(attached(UUID.randomUUID(), List.of(missing, deleted, ok)));

		assertThat(okMedia.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(deletedMedia.getStatus()).isEqualTo(MediaStatus.TEMP);
		verify(processedEventRepository).saveAndFlush(any());
	}

	@Test
	void 이미_ATTACHED인_파일은_그대로_둔다() {
		UUID uuid = UUID.randomUUID();
		Media media = temp(uuid);
		UUID firstActor = UUID.randomUUID();
		media.attach(firstActor);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(media));

		service.attach(attached(UUID.randomUUID(), List.of(uuid)));

		assertThat(media.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(media.getUpdatedBy()).isEqualTo(firstActor);
	}

	@Test
	void Detached면_상태는_그대로_두고_삭제_표시와_처리_기록을_남긴다() {
		UUID eventId = UUID.randomUUID();
		UUID tempUuid = UUID.randomUUID(), attachedUuid = UUID.randomUUID();
		Media tempMedia = temp(tempUuid), attachedMedia = temp(attachedUuid);
		attachedMedia.attach(uploader);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(tempMedia, attachedMedia));

		service.detach(detached(eventId, List.of(tempUuid, attachedUuid)));

		assertThat(tempMedia.isDeleted()).isTrue();
		assertThat(tempMedia.getStatus()).isEqualTo(MediaStatus.TEMP);
		assertThat(attachedMedia.isDeleted()).isTrue();
		assertThat(attachedMedia.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(attachedMedia.getUpdatedBy()).isEqualTo(actor);
		ArgumentCaptor<ProcessedEvent> saved = ArgumentCaptor.forClass(ProcessedEvent.class);
		verify(processedEventRepository).saveAndFlush(saved.capture());
		assertThat(saved.getValue().getEventId()).isEqualTo(eventId);
		assertThat(saved.getValue().getEventType()).isEqualTo("MediaDetached");
	}

	@Test
	void 이미_처리한_Detached면_파일을_조회하지도_바꾸지도_않는다() {
		UUID eventId = UUID.randomUUID();
		given(processedEventRepository.existsById(eventId)).willReturn(true);

		service.detach(detached(eventId, List.of(UUID.randomUUID())));

		verify(mediaRepository, never()).findAllByUuidIn(any());
		verify(processedEventRepository, never()).saveAndFlush(any());
	}

	@Test
	void Detached에서_없는_파일은_건너뛰고_이미_삭제된_파일은_그대로_둔다() {
		UUID ok = UUID.randomUUID(), missing = UUID.randomUUID(), deleted = UUID.randomUUID();
		Media okMedia = temp(ok), deletedMedia = temp(deleted);
		deletedMedia.markDeleted(uploader);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(deletedMedia, okMedia));

		service.detach(detached(UUID.randomUUID(), List.of(missing, deleted, ok)));

		assertThat(okMedia.isDeleted()).isTrue();
		assertThat(deletedMedia.isDeleted()).isTrue();
		assertThat(deletedMedia.getUpdatedBy()).isEqualTo(uploader);
		verify(processedEventRepository).saveAndFlush(any());
	}

	private Media privateFile(UUID uuid) {
		return Media.createPrivateFile(uuid, "application/pdf", "a.pdf", "documents/" + uuid + ".pdf", 1L, uploader);
	}

	@Test
	void 비공개_파일은_Attached로_건드리지_않는다() {
		UUID uuid = UUID.randomUUID();
		Media file = privateFile(uuid);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(file));

		service.attach(attached(UUID.randomUUID(), List.of(uuid)));

		assertThat(file.getUpdatedBy()).isNull();
	}

	@Test
	void 비공개_파일은_Detached로_삭제_표시하지_않는다() {
		UUID uuid = UUID.randomUUID();
		Media file = privateFile(uuid);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(file));

		service.detach(detached(UUID.randomUUID(), List.of(uuid)));

		assertThat(file.isDeleted()).isFalse();
		assertThat(file.getUpdatedBy()).isNull();
	}
}
