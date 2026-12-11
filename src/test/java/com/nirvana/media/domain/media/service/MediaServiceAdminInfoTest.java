package com.nirvana.media.domain.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.nirvana.media.domain.media.dto.AdminMediaInfoResponse;
import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

class MediaServiceAdminInfoTest {

	private MediaRepository repository;
	private MediaService service;
	private final UUID owner = UUID.randomUUID();

	@BeforeEach
	void setUp() {
		repository = mock(MediaRepository.class);
		service = new MediaService(repository, "https://cdn/");
	}

	@Test
	void 증빙_파일은_mediaUrl_없이_storageKey를_돌려준다() {
		UUID uuid = UUID.randomUUID();
		Media file = Media.createPrivateFile(uuid, "application/pdf", "a.pdf", "documents/a.pdf", 10L, owner);
		given(repository.findByUuidAndDeletedFalse(uuid)).willReturn(Optional.of(file));

		AdminMediaInfoResponse response = service.getAdminMediaInfo(uuid);

		assertThat(response.mediaUuid()).isEqualTo(uuid);
		assertThat(response.mediaType()).isEqualTo(MediaType.FILE);
		assertThat(response.storageKey()).isEqualTo("documents/a.pdf");
		assertThat(response.mediaUrl()).isNull();
		assertThat(response.status()).isEqualTo(MediaStatus.ATTACHED);
		assertThat(response.createdBy()).isEqualTo(owner);
	}

	@Test
	void 이미지는_mediaUrl과_storageKey를_함께_돌려준다() {
		UUID uuid = UUID.randomUUID();
		Media image = Media.create(uuid, MediaType.IMAGE, "image/png", "a.png", "https://cdn/media/a.png",
			"media/a.png", 1L, owner);
		given(repository.findByUuidAndDeletedFalse(uuid)).willReturn(Optional.of(image));

		AdminMediaInfoResponse response = service.getAdminMediaInfo(uuid);

		assertThat(response.mediaUrl()).isEqualTo("https://cdn/media/a.png");
		assertThat(response.storageKey()).isEqualTo("media/a.png");
		assertThat(response.status()).isEqualTo(MediaStatus.TEMP);
	}

	@Test
	void 없거나_삭제_표시된_파일이면_MEDIA_NOT_FOUND다() {
		UUID uuid = UUID.randomUUID();
		given(repository.findByUuidAndDeletedFalse(uuid)).willReturn(Optional.empty());

		assertThatThrownBy(() -> service.getAdminMediaInfo(uuid))
			.isInstanceOfSatisfying(BusinessException.class,
				exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.MEDIA_NOT_FOUND));
	}
}
