package com.nirvana.media.domain.media.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.nirvana.media.domain.media.dto.RegisterMediaResponse;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.auth.InternalAuthTestSupport;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = MediaController.class, properties = InternalAuthTestSupport.SECRET_PROPERTY)
class MediaControllerTest {

	private static final String URL = "/api/v1/media";
	private static final String USER = "11111111-1111-1111-1111-111111111111";
	private static final long TEN_MB = 10L * 1024 * 1024;

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	MediaService mediaService;

	private static String file(String storageKey, String originalFileName, String mimeType, long fileSize) {
		return "{\"storageKey\":\"" + storageKey + "\",\"originalFileName\":\"" + originalFileName
			+ "\",\"mimeType\":\"" + mimeType + "\",\"fileSize\":" + fileSize + "}";
	}

	private static String key(String extension) {
		return "media/" + UUID.randomUUID() + "." + extension;
	}

	private static String validFile() {
		return file(key("jpg"), "a.jpg", "image/jpeg", 12345);
	}

	private static String body(String... files) {
		return "{\"files\":[" + String.join(",", files) + "]}";
	}

	private ResultActions call(String accountType, String body) throws Exception {
		return mockMvc.perform(post(URL)
			.header(InternalAuthTestSupport.HEADER, InternalAuthTestSupport.SECRET)
			.header("X-User-Id", USER)
			.header("X-Account-Type", accountType)
			.contentType(MediaType.APPLICATION_JSON)
			.content(body));
	}

	@Test
	void USER가_파일_정보를_보내면_201과_파일별_결과를_돌려준다() throws Exception {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		given(mediaService.registerMedia(any(), any())).willReturn(List.of(
			new RegisterMediaResponse(a, "https://cdn/media/" + a + ".jpg", MediaStatus.TEMP),
			new RegisterMediaResponse(b, "https://cdn/media/" + b + ".webp", MediaStatus.TEMP)));

		call("USER", body(file("media/" + a + ".jpg", "a.jpg", "image/jpeg", 1),
			file("media/" + b + ".webp", "b.webp", "image/webp", TEN_MB)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data[0].mediaUuid").value(a.toString()))
			.andExpect(jsonPath("$.data[0].mediaUrl").value("https://cdn/media/" + a + ".jpg"))
			.andExpect(jsonPath("$.data[0].status").value("TEMP"))
			.andExpect(jsonPath("$.data[1].mediaUuid").value(b.toString()));

		ArgumentCaptor<CurrentAccount> account = ArgumentCaptor.forClass(CurrentAccount.class);
		verify(mediaService).registerMedia(account.capture(), any());
		assertThat(account.getValue().accountId()).isEqualTo(UUID.fromString(USER));
	}

	@Test
	void OPERATOR도_저장할_수_있고_jpg와_png를_받는다() throws Exception {
		given(mediaService.registerMedia(any(), any())).willReturn(List.of());
		call("OPERATOR", body(file(key("jpg"), "a.jpg", "image/jpeg", 1), file(key("png"), "b.png", "image/png", 1)))
			.andExpect(status().isCreated());
	}

	@Test
	void 파일_10개는_받는다() throws Exception {
		given(mediaService.registerMedia(any(), any())).willReturn(List.of());
		String files = IntStream.range(0, 10).mapToObj(i -> validFile()).collect(Collectors.joining(","));
		call("USER", body(files)).andExpect(status().isCreated());
	}

	@Test
	void ADMIN도_공지_이미지를_저장할_수_있다() throws Exception {
		call("ADMIN", body(validFile())).andExpect(status().isCreated());
	}

	@Test
	void 인증_헤더가_없으면_401이다() throws Exception {
		mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body(validFile())))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verify(mediaService, never()).registerMedia(any(), any());
	}

	@Test
	void 이미_저장된_uuid면_409와_MEDIA_ALREADY_EXISTS를_돌려준다() throws Exception {
		given(mediaService.registerMedia(any(), any()))
			.willThrow(new BusinessException(ErrorCode.MEDIA_ALREADY_EXISTS));
		call("USER", body(validFile()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.error.code").value("MEDIA_ALREADY_EXISTS"));
	}

	private void assertInvalid(String body, String field) throws Exception {
		call("USER", body)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value(field));
		verify(mediaService, never()).registerMedia(any(), any());
	}

	@Test
	void 빈_목록이면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(), "files");
	}

	@Test
	void 파일_11개면_400과_details를_돌려준다() throws Exception {
		String files = IntStream.range(0, 11).mapToObj(i -> validFile()).collect(Collectors.joining(","));
		assertInvalid(body(files), "files");
	}

	@Test
	void 목록_원소가_null이면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body("null"), "files[0]");
	}

	@Test
	void 저장_경로가_media_UUID_형식이_아니면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file("uploads/a.jpg", "a.jpg", "image/jpeg", 1)), "files[0].storageKey");
	}

	@Test
	void 저장_경로의_UUID가_대문자면_400과_details를_돌려준다() throws Exception {
		String upper = "media/" + UUID.randomUUID().toString().toUpperCase() + ".jpg";
		assertInvalid(body(file(upper, "a.jpg", "image/jpeg", 1)), "files[0].storageKey");
	}

	@Test
	void 허용하지_않는_확장자면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("gif"), "a.gif", "image/jpeg", 1)), "files[0].storageKey");
	}

	@Test
	void 저장_경로_확장자가_jpeg면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpeg"), "a.jpeg", "image/jpeg", 1)), "files[0].storageKey");
	}

	@Test
	void 확장자가_파일_형식과_다르면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("png"), "a.png", "image/jpeg", 1)), "files[0].extensionMatchingMimeType");
	}

	@Test
	void 허용하지_않는_파일_형식이면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpg"), "a.svg", "image/svg+xml", 1)), "files[0].mimeTypeAllowed");
	}

	@Test
	void 파일_크기가_0이면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpg"), "a.jpg", "image/jpeg", 0)), "files[0].fileSize");
	}

	@Test
	void 파일_크기가_10MB를_넘으면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpg"), "a.jpg", "image/jpeg", TEN_MB + 1)), "files[0].fileSize");
	}

	@Test
	void 원래_파일명이_255자를_넘으면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpg"), "a".repeat(256), "image/jpeg", 1)), "files[0].originalFileName");
	}

	@Test
	void 원래_파일명이_비어_있으면_400과_details를_돌려준다() throws Exception {
		assertInvalid(body(file(key("jpg"), " ", "image/jpeg", 1)), "files[0].originalFileName");
	}

	@Test
	void 같은_저장_경로가_두_번_있으면_400과_details를_돌려준다() throws Exception {
		String storageKey = key("jpg");
		assertInvalid(body(file(storageKey, "a.jpg", "image/jpeg", 1), file(storageKey, "b.jpg", "image/jpeg", 1)),
			"storageKeysUnique");
	}
}
