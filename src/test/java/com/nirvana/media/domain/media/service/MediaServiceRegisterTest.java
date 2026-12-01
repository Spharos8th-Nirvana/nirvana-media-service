package com.nirvana.media.domain.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

import com.nirvana.media.domain.media.dto.RegisterMediaRequest;
import com.nirvana.media.domain.media.dto.RegisterMediaRequest.MediaFile;
import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.auth.AccountType;
import com.nirvana.media.global.auth.Requester;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

class MediaServiceRegisterTest {

	private static final String CDN = "https://cdn.nirvana.com/";

	private MediaRepository repository;
	private MediaService service;
	private final Requester requester = new Requester(UUID.randomUUID(), AccountType.USER);

	@BeforeEach
	void setUp() {
		repository = mock(MediaRepository.class);
		service = new MediaService(repository, CDN);
	}

	private static MediaFile file(UUID uuid, String extension, String mimeType) {
		return new MediaFile("media/" + uuid + "." + extension, "원본." + extension, mimeType, 12345L);
	}

	@SuppressWarnings("unchecked")
	private ArgumentCaptor<List<Media>> savedCaptor() {
		return ArgumentCaptor.forClass(List.class);
	}

	@Test
	void 저장_경로의_uuid로_TEMP_파일을_요청_순서대로_저장한다() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		given(repository.saveAllAndFlush(anyList())).willAnswer(invocation -> invocation.getArgument(0));

		List<RegisterMediaResponse> response = service.registerMedia(requester,
			new RegisterMediaRequest(List.of(file(a, "jpeg", "image/jpeg"), file(b, "webp", "image/webp"))));

		assertThat(response).extracting(RegisterMediaResponse::mediaUuid, RegisterMediaResponse::mediaUrl,
				RegisterMediaResponse::status)
			.containsExactly(
				tuple(a, CDN + "media/" + a + ".jpeg", MediaStatus.TEMP),
				tuple(b, CDN + "media/" + b + ".webp", MediaStatus.TEMP));
		ArgumentCaptor<List<Media>> saved = savedCaptor();
		verify(repository).saveAllAndFlush(saved.capture());
		Media first = saved.getValue().get(0);
		assertThat(first.getStorageKey()).isEqualTo("media/" + a + ".jpeg");
		assertThat(first.getMimeType()).isEqualTo("image/jpeg");
		assertThat(first.getMediaType()).isEqualTo(MediaType.IMAGE);
		assertThat(first.getOriginalFileName()).isEqualTo("원본.jpeg");
		assertThat(first.getFileSize()).isEqualTo(12345L);
		assertThat(first.getCreatedBy()).isEqualTo(requester.accountUuid());
		assertThat(first.isDeleted()).isFalse();
		verify(repository).existsByUuidIn(List.of(a, b));
	}

	@Test
	void 이미_저장된_uuid가_하나라도_있으면_409이고_아무것도_저장하지_않는다() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		given(repository.existsByUuidIn(List.of(a, b))).willReturn(true);

		assertThatThrownBy(() -> service.registerMedia(requester,
			new RegisterMediaRequest(List.of(file(a, "png", "image/png"), file(b, "png", "image/png")))))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException)exception).getErrorCode())
			.isEqualTo(ErrorCode.MEDIA_ALREADY_EXISTS);
		verify(repository, never()).saveAllAndFlush(anyList());
	}

	@Test
	void 확인_뒤_같은_uuid가_먼저_저장돼_유니크_키에_걸리면_409다() {
		given(repository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("UK_media_uuid"));

		assertThatThrownBy(() -> service.registerMedia(requester,
			new RegisterMediaRequest(List.of(file(UUID.randomUUID(), "jpg", "image/jpeg")))))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException)exception).getErrorCode())
			.isEqualTo(ErrorCode.MEDIA_ALREADY_EXISTS);
	}
}
