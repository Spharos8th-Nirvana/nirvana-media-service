package com.nirvana.media.domain.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.nirvana.media.domain.media.dto.AttachabilityCheckRequest;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.repository.MediaRepository;

class MediaServiceAttachabilityTest {

	private MediaRepository repository;
	private MediaService service;
	private final UUID user = UUID.randomUUID();
	private final UUID other = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		repository = mock(MediaRepository.class);
		service = new MediaService(repository, "https://cdn/");
	}

	private static Media temp(UUID uuid, UUID owner) {
		return Media.create(uuid, MediaType.IMAGE, "image/png", "a.png", "https://cdn/k", "k", 1L, owner);
	}

	@Test
	void 파일마다_실패_이유를_요청_순서대로_쿼리_한_번으로_판정한다() {
		UUID ok = UUID.randomUUID(), missing = UUID.randomUUID(), deleted = UUID.randomUUID(),
			notOwned = UUID.randomUUID(), attached = UUID.randomUUID(),
			deletedOther = UUID.randomUUID();
		Media del = temp(deleted, user);
		del.markDeleted(user);
		Media att = temp(attached, user);
		att.attach(user);
		Media delOther = temp(deletedOther, other);
		delOther.markDeleted(other);
		given(repository.findAllByUuidIn(any())).willReturn(List.of(
			att, temp(notOwned, other), del, temp(ok, user), delOther));

		List<UUID> order = List.of(attached, ok, missing, deleted, notOwned, deletedOther);
		AttachabilityCheckResponse r = service.checkAttachability(new AttachabilityCheckRequest(user, order));

		assertThat(r.attachable()).isFalse();
		assertThat(r.results()).extracting(MediaAttachability::mediaUuid, MediaAttachability::attachable,
			MediaAttachability::reason).containsExactly(
			tuple(attached, false, "MEDIA_ALREADY_ATTACHED"),
			tuple(ok, true, null),
			tuple(missing, false, "MEDIA_NOT_FOUND"),
			tuple(deleted, false, "MEDIA_NOT_FOUND"),
			tuple(notOwned, false, "MEDIA_NOT_OWNED"),
			tuple(deletedOther, false, "MEDIA_NOT_FOUND"));
		verify(repository, times(1)).findAllByUuidIn(order);
		assertThat(att.getStatus()).isEqualTo(MediaStatus.ATTACHED);
	}

	@Test
	void 모두_내가_올린_TEMP_파일이면_전체_통과다() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		given(repository.findAllByUuidIn(any())).willReturn(List.of(temp(b, user), temp(a, user)));
		AttachabilityCheckResponse r = service.checkAttachability(new AttachabilityCheckRequest(user, List.of(a, b)));
		assertThat(r.attachable()).isTrue();
		assertThat(r.results()).extracting(MediaAttachability::mediaUuid).containsExactly(a, b);
	}

	@Test
	void 비공개_파일은_본인_것이어도_없는_파일로_본다() {
		UUID file = UUID.randomUUID();
		given(repository.findAllByUuidIn(any())).willReturn(List.of(
			Media.createPrivateFile(file, "application/pdf", "a.pdf", "documents/" + file + ".pdf", 1L, user)));

		AttachabilityCheckResponse r = service.checkAttachability(new AttachabilityCheckRequest(user, List.of(file)));

		assertThat(r.attachable()).isFalse();
		assertThat(r.results()).extracting(MediaAttachability::reason).containsExactly("MEDIA_NOT_FOUND");
	}
}
