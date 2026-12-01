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
import com.nirvana.media.domain.media.repository.MediaRepository;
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

	private Media uploading(UUID uuid) {
		return Media.create(uuid, MediaType.IMAGE, "image/png", "a.png", "https://cdn/k", "k", 1L, uploader);
	}

	private Media temp(UUID uuid) {
		Media media = uploading(uuid);
		media.completeUpload(uploader);
		return media;
	}

	private MediaLifecycleEvent attached(UUID eventId, List<UUID> mediaUuids) {
		return new MediaLifecycleEvent(eventId, MediaLifecycleEvent.MEDIA_ATTACHED, mediaUuids, "POST",
			UUID.randomUUID(), actor, Instant.parse("2026-11-30T12:00:00Z"));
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
	void 없는_파일_삭제된_파일_UPLOADING_파일은_건너뛰고_나머지는_붙인다() {
		UUID ok = UUID.randomUUID(), missing = UUID.randomUUID(), deleted = UUID.randomUUID(),
			notUploaded = UUID.randomUUID();
		Media okMedia = temp(ok), deletedMedia = temp(deleted), uploadingMedia = uploading(notUploaded);
		deletedMedia.markDeleted(uploader);
		given(mediaRepository.findAllByUuidIn(any())).willReturn(List.of(deletedMedia, uploadingMedia, okMedia));

		service.attach(attached(UUID.randomUUID(), List.of(missing, deleted, notUploaded, ok)));

		assertThat(okMedia.getStatus()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(deletedMedia.getStatus()).isEqualTo(MediaStatus.TEMP);
		assertThat(uploadingMedia.getStatus()).isEqualTo(MediaStatus.UPLOADING);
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
}
