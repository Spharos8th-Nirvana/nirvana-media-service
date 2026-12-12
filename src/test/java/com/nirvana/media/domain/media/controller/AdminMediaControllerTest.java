package com.nirvana.media.domain.media.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.nirvana.media.domain.media.dto.AdminMediaInfoResponse;
import com.nirvana.media.domain.media.entity.MediaStatus;
import com.nirvana.media.domain.media.entity.MediaType;
import com.nirvana.media.domain.media.service.MediaService;
import com.nirvana.media.global.auth.InternalAuthTestSupport;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

@org.springframework.boot.autoconfigure.ImportAutoConfiguration(com.nirvana.internalauth.InternalAuthConfiguration.class)
@WebMvcTest(controllers = AdminMediaController.class, properties = InternalAuthTestSupport.SECRET_PROPERTY)
class AdminMediaControllerTest {

	private static final String URL = "/api/v1/admin/media/";
	private static final String ADMIN = "22222222-2222-2222-2222-222222222222";

	@Autowired
	MockMvc mockMvc;

	@MockitoBean
	MediaService mediaService;

	private ResultActions call(String accountType, String mediaUuid) throws Exception {
		return mockMvc.perform(get(URL + mediaUuid)
			.header(InternalAuthTestSupport.HEADER, InternalAuthTestSupport.SECRET)
			.header("X-User-Id", ADMIN)
			.header("X-Account-Type", accountType));
	}

	@Test
	void ADMIN이_증빙_파일을_조회하면_200과_storageKey를_돌려준다() throws Exception {
		UUID mediaUuid = UUID.randomUUID();
		UUID operator = UUID.randomUUID();
		given(mediaService.getAdminMediaInfo(mediaUuid)).willReturn(new AdminMediaInfoResponse(mediaUuid,
			MediaType.FILE, "application/pdf", "사업자등록증.pdf", 2048L, "documents/" + mediaUuid + ".pdf",
			null, MediaStatus.ATTACHED, operator, LocalDateTime.of(2026, 12, 12, 1, 2, 3)));

		call("ADMIN", mediaUuid.toString())
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.success").value(true))
			.andExpect(jsonPath("$.data.mediaUuid").value(mediaUuid.toString()))
			.andExpect(jsonPath("$.data.mediaType").value("FILE"))
			.andExpect(jsonPath("$.data.mimeType").value("application/pdf"))
			.andExpect(jsonPath("$.data.originalFileName").value("사업자등록증.pdf"))
			.andExpect(jsonPath("$.data.fileSize").value(2048))
			.andExpect(jsonPath("$.data.storageKey").value("documents/" + mediaUuid + ".pdf"))
			.andExpect(jsonPath("$.data.mediaUrl").isEmpty())
			.andExpect(jsonPath("$.data.status").value("ATTACHED"))
			.andExpect(jsonPath("$.data.createdBy").value(operator.toString()))
			.andExpect(jsonPath("$.data.createdAt").value("2026-12-12T01:02:03"))
			.andExpect(jsonPath("$.error").isEmpty());
	}

	@Test
	void ADMIN이_아니면_403이고_서비스를_부르지_않는다() throws Exception {
		call("USER", UUID.randomUUID().toString())
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
		call("OPERATOR", UUID.randomUUID().toString())
			.andExpect(status().isForbidden());
		verify(mediaService, never()).getAdminMediaInfo(any());
	}

	@Test
	void 인증_헤더가_없으면_401이다() throws Exception {
		mockMvc.perform(get(URL + UUID.randomUUID()))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
		verify(mediaService, never()).getAdminMediaInfo(any());
	}

	@Test
	void 없거나_삭제된_파일이면_404와_MEDIA_NOT_FOUND를_돌려준다() throws Exception {
		UUID mediaUuid = UUID.randomUUID();
		given(mediaService.getAdminMediaInfo(mediaUuid)).willThrow(new BusinessException(ErrorCode.MEDIA_NOT_FOUND));

		call("ADMIN", mediaUuid.toString())
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.success").value(false))
			.andExpect(jsonPath("$.error.code").value("MEDIA_NOT_FOUND"));
	}

	@Test
	void mediaUuid_형식이_틀리면_400이다() throws Exception {
		call("ADMIN", "not-a-uuid")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		verify(mediaService, never()).getAdminMediaInfo(any());
	}
}
