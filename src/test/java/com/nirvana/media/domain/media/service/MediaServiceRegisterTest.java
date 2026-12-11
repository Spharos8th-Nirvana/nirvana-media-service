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
import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

class MediaServiceRegisterTest {

	private static final String CDN = "https://cdn.nirvana.com/";

	private MediaRepository repository;
	private MediaService service;
	private final CurrentAccount account = new CurrentAccount(UUID.randomUUID(), AccountType.USER, null);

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

		List<RegisterMediaResponse> response = service.registerMedia(account,
			new RegisterMediaRequest(List.of(file(a, "jpg", "image/jpeg"), file(b, "webp", "image/webp"))));

		assertThat(response).extracting(RegisterMediaResponse::mediaUuid, RegisterMediaResponse::mediaUrl,
				RegisterMediaResponse::status)
			.containsExactly(
				tuple(a, CDN + "media/" + a + ".jpg", MediaStatus.TEMP),
				tuple(b, CDN + "media/" + b + ".webp", MediaStatus.TEMP));
		ArgumentCaptor<List<Media>> saved = savedCaptor();
		verify(repository).saveAllAndFlush(saved.capture());
		Media first = saved.getValue().get(0);
		assertThat(first.getStorageKey()).isEqualTo("media/" + a + ".jpg");
		assertThat(first.getMimeType()).isEqualTo("image/jpeg");
		assertThat(first.getMediaType()).isEqualTo(MediaType.IMAGE);
		assertThat(first.getOriginalFileName()).isEqualTo("원본.jpg");
		assertThat(first.getFileSize()).isEqualTo(12345L);
		assertThat(first.getCreatedBy()).isEqualTo(account.accountId());
		assertThat(first.isDeleted()).isFalse();
		verify(repository).findAllByUuidIn(List.of(a, b));
	}

	private static Media registered(UUID uuid, String extension, String mimeType, UUID uploaderUuid) {
		String storageKey = "media/" + uuid + "." + extension;
		return Media.create(uuid, MediaType.IMAGE, mimeType, "원본." + extension, CDN + storageKey, storageKey, 12345L,
			uploaderUuid);
	}

	private void assertAlreadyExists(RegisterMediaRequest request) {
		assertThatThrownBy(() -> service.registerMedia(account, request))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException)exception).getErrorCode())
			.isEqualTo(ErrorCode.MEDIA_ALREADY_EXISTS);
		verify(repository, never()).saveAllAndFlush(anyList());
	}

	@Test
	void 본인이_같은_값으로_다시_보내면_저장하지_않고_저장된_파일을_돌려준다() {
		UUID a = UUID.randomUUID();
		given(repository.findAllByUuidIn(List.of(a)))
			.willReturn(List.of(registered(a, "png", "image/png", account.accountId())));

		List<RegisterMediaResponse> response = service.registerMedia(account,
			new RegisterMediaRequest(List.of(file(a, "png", "image/png"))));

		assertThat(response).extracting(RegisterMediaResponse::mediaUuid, RegisterMediaResponse::status)
			.containsExactly(tuple(a, MediaStatus.TEMP));
		verify(repository, never()).saveAllAndFlush(anyList());
	}

	@Test
	void 저장된_파일과_새_파일이_섞이면_새_파일만_저장하고_요청_순서대로_돌려준다() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		given(repository.findAllByUuidIn(List.of(a, b)))
			.willReturn(List.of(registered(b, "png", "image/png", account.accountId())));
		given(repository.saveAllAndFlush(anyList())).willAnswer(invocation -> invocation.getArgument(0));

		List<RegisterMediaResponse> response = service.registerMedia(account,
			new RegisterMediaRequest(List.of(file(a, "jpg", "image/jpeg"), file(b, "png", "image/png"))));

		assertThat(response).extracting(RegisterMediaResponse::mediaUuid).containsExactly(a, b);
		ArgumentCaptor<List<Media>> saved = savedCaptor();
		verify(repository).saveAllAndFlush(saved.capture());
		assertThat(saved.getValue()).extracting(Media::getUuid).containsExactly(a);
	}

	@Test
	void 같은_uuid가_남의_파일이면_409이고_아무것도_저장하지_않는다() {
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		given(repository.findAllByUuidIn(List.of(a, b)))
			.willReturn(List.of(registered(b, "png", "image/png", UUID.randomUUID())));

		assertAlreadyExists(
			new RegisterMediaRequest(List.of(file(a, "png", "image/png"), file(b, "png", "image/png"))));
	}

	@Test
	void 같은_uuid가_다른_경로로_저장돼_있으면_409다() {
		UUID a = UUID.randomUUID();
		given(repository.findAllByUuidIn(List.of(a)))
			.willReturn(List.of(registered(a, "png", "image/png", account.accountId())));

		assertAlreadyExists(new RegisterMediaRequest(List.of(file(a, "jpg", "image/jpeg"))));
	}

	@Test
	void 같은_uuid가_삭제된_파일이면_409다() {
		UUID a = UUID.randomUUID();
		Media deleted = registered(a, "png", "image/png", account.accountId());
		deleted.markDeleted(account.accountId());
		given(repository.findAllByUuidIn(List.of(a))).willReturn(List.of(deleted));

		assertAlreadyExists(new RegisterMediaRequest(List.of(file(a, "png", "image/png"))));
	}

	@Test
	void 확인_뒤_같은_uuid가_먼저_저장돼_유니크_키에_걸리면_409다() {
		given(repository.saveAllAndFlush(anyList())).willThrow(new DataIntegrityViolationException("UK_media_uuid"));

		assertThatThrownBy(() -> service.registerMedia(account,
			new RegisterMediaRequest(List.of(file(UUID.randomUUID(), "jpg", "image/jpeg")))))
			.isInstanceOf(BusinessException.class)
			.extracting(exception -> ((BusinessException)exception).getErrorCode())
			.isEqualTo(ErrorCode.MEDIA_ALREADY_EXISTS);
	}

	@Test
	void 같은_uuid가_비공개_파일이면_본인_것이어도_409다() {
		UUID uuid = UUID.randomUUID();
		given(repository.findAllByUuidIn(anyList())).willReturn(List.of(Media.createPrivateFile(uuid,
			"application/pdf", "a.pdf", "documents/" + uuid + ".pdf", 1L, account.accountId())));

		assertAlreadyExists(new RegisterMediaRequest(List.of(file(uuid, "jpg", "image/jpeg"))));
	}
}
