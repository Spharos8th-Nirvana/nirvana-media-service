package com.nirvana.media.domain.media.controller;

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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse;
import com.nirvana.media.domain.media.dto.AttachabilityCheckResponse.MediaAttachability;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.auth.InternalAuthTestSupport;
import com.nirvana.media.global.exception.ErrorCode;

@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = InternalMediaController.class, properties = InternalAuthTestSupport.SECRET_PROPERTY)
class InternalMediaControllerTest {

	private static final String URL = "/internal/v1/media/attachability-checks";
	private static final String USER = "11111111-1111-1111-1111-111111111111";

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	MediaService mediaService;

	// 서비스 간 호출은 헤더 없이 온다(팀 결정 34).
	@Test
	void 헤더_없이_호출하면_통과해_서비스를_부른다() throws Exception {
		given(mediaService.checkAttachability(any())).willReturn(AttachabilityCheckResponse.from(List.of()));
		call("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[" + uuids(1) + "]}").andExpect(status().isOk());
		verify(mediaService).checkAttachability(any());
	}

	@Test
	void 틀린_내부_토큰을_붙이면_401_INVALID_INTERNAL_TOKEN() throws Exception {
		mockMvc.perform(post(URL).header(InternalAuthTestSupport.HEADER, InternalAuthTestSupport.SECRET + "x")
				.contentType(MediaType.APPLICATION_JSON).content("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[" + uuids(1) + "]}"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
		verify(mediaService, never()).checkAttachability(any());
	}

	private static String uuids(int n) {
		return IntStream.range(0, n).mapToObj(i -> "\"" + UUID.randomUUID() + "\"").collect(Collectors.joining(","));
	}

	private ResultActions call(String body) throws Exception {
		return mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void 파일별_결과를_200으로_돌려준다() throws Exception {
		UUID a = UUID.randomUUID();
		UUID b = UUID.randomUUID();
		given(mediaService.checkAttachability(any())).willReturn(AttachabilityCheckResponse.from(List.of(
			MediaAttachability.pass(a), MediaAttachability.fail(b, ErrorCode.MEDIA_NOT_OWNED))));
		call("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[\"" + a + "\",\"" + b + "\"]}")
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.attachable").value(false))
			.andExpect(jsonPath("$.data.results[0].mediaUuid").value(a.toString()))
			.andExpect(jsonPath("$.data.results[0].attachable").value(true))
			.andExpect(jsonPath("$.data.results[0].reason").doesNotExist())
			.andExpect(jsonPath("$.data.results[1].reason").value("MEDIA_NOT_OWNED"));
	}

	@Test
	void 파일_50개는_받는다() throws Exception {
		given(mediaService.checkAttachability(any())).willReturn(AttachabilityCheckResponse.from(List.of()));
		call("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[" + uuids(50) + "]}").andExpect(status().isOk());
	}

	private void assertInvalid(String body, String field) throws Exception {
		call(body)
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
			.andExpect(jsonPath("$.error.details[0].field").value(field));
		verify(mediaService, never()).checkAttachability(any());
	}

	@Test
	void 빈_목록이면_400과_details를_돌려준다() throws Exception {
		assertInvalid("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[]}", "mediaUuids");
	}

	@Test
	void 목록이_없으면_400과_details를_돌려준다() throws Exception {
		assertInvalid("{\"userUuid\":\"" + USER + "\"}", "mediaUuids");
	}

	@Test
	void 파일_51개면_400과_details를_돌려준다() throws Exception {
		assertInvalid("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[" + uuids(51) + "]}", "mediaUuids");
	}

	@Test
	void 같은_uuid가_두_번_있으면_400과_details를_돌려준다() throws Exception {
		String u = UUID.randomUUID().toString();
		assertInvalid("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[\"" + u + "\",\"" + u + "\"]}", "mediaUuidsUnique");
	}

	@Test
	void 목록_원소가_null이면_400과_details를_돌려준다() throws Exception {
		assertInvalid("{\"userUuid\":\"" + USER + "\",\"mediaUuids\":[null]}", "mediaUuids[0]");
	}

	@Test
	void userUuid가_없으면_400과_details를_돌려준다() throws Exception {
		assertInvalid("{\"mediaUuids\":[" + uuids(1) + "]}", "userUuid");
	}
}
