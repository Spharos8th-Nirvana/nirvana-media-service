package com.nirvana.media.global.auth;

import com.nirvana.internalauth.AccountType;
import com.nirvana.internalauth.CurrentAccount;
import com.nirvana.internalauth.InternalAuthFilter;
import com.nirvana.internalauth.LoginAccount;
import com.nirvana.internalauth.RequireAccountType;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.micrometer.observation.autoconfigure.ObservationAutoConfiguration;
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.brave.autoconfigure.BraveAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcObservationAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.global.response.ApiResponse;

// 공통 내부 인증 필터와 @LoginAccount·@RequireAccountType 처리를 함께 확인한다. 막힌 응답의 traceId까지 보려고 트레이싱 설정을 가져온다.
@WebMvcTest(controllers = InternalAuthFilterWebMvcTest.TestController.class,
	properties = InternalAuthTestSupport.SECRET_PROPERTY)
@Import(InternalAuthFilterWebMvcTest.TestController.class)
@ImportAutoConfiguration({
	com.nirvana.internalauth.InternalAuthConfiguration.class,
	ObservationAutoConfiguration.class,
	MicrometerTracingAutoConfiguration.class,
	BraveAutoConfiguration.class,
	WebMvcObservationAutoConfiguration.class
})
class InternalAuthFilterWebMvcTest {

	private static final String URL = "/test/internal-auth";
	private static final String ADMIN_URL = "/test/internal-auth/admin";
	private static final String ACCOUNT_UUID = "3f2504e0-4f89-41d3-9a0c-0305e82c3301";
	private static final String TRACE_ID = "4bf92f3577b34da6a3ce929d0e0e4736";
	private static final String TRACEPARENT = "00-" + TRACE_ID + "-00f067aa0ba902b7-01";

	@Autowired
	private MockMvc mockMvc;

	@Test
	void 시크릿이_맞고_신원_헤더가_있으면_요청자로_통과한다() throws Exception {
		mockMvc.perform(withSecret(as("USER", get(URL))))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data").value(ACCOUNT_UUID));
	}

	@Test
	void 세_헤더가_모두_없으면_필터는_통과시키고_로그인_필요_API는_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get(URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@Test
	void 시크릿만_있고_신원_헤더가_없으면_로그인_필요_API는_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(withSecret(get(URL)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	@Test
	void 시크릿_없이_신원_헤더만_오면_401_INVALID_INTERNAL_TOKEN을_공통_오류_형식으로_준다() throws Exception {
		mockMvc.perform(as("USER", get(URL)).header("traceparent", TRACEPARENT))
			.andExpect(status().isUnauthorized())
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "INVALID_INTERNAL_TOKEN", "message": "게이트웨이를 거치지 않은 요청입니다.", "traceId": "%s" }
				}
				""".formatted(TRACE_ID), JsonCompareMode.STRICT));
	}

	@Test
	void 시크릿이_틀리면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		mockMvc.perform(as("USER", get(URL)).header(InternalAuthTestSupport.HEADER, InternalAuthTestSupport.SECRET + "x"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
	}

	@Test
	void 시크릿이_맞아도_신원_헤더가_하나만_있으면_401_INVALID_INTERNAL_TOKEN이다() throws Exception {
		mockMvc.perform(withSecret(get(URL)).header("X-User-Id", ACCOUNT_UUID))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
		mockMvc.perform(withSecret(get(URL)).header("X-Account-Type", "USER"))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"GUEST", "user", ""})
	void 시크릿이_맞아도_역할_값이_틀리면_401_INVALID_INTERNAL_TOKEN이다(String accountType) throws Exception {
		mockMvc.perform(withSecret(as(accountType, get(URL))))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("INVALID_INTERNAL_TOKEN"));
	}

	@Test
	void ADMIN_전용_API에_ADMIN은_통과한다() throws Exception {
		mockMvc.perform(withSecret(as("ADMIN", get(ADMIN_URL))))
			.andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"USER", "OPERATOR"})
	void ADMIN_전용_API에_ADMIN이_아니면_403_FORBIDDEN이다(String accountType) throws Exception {
		mockMvc.perform(withSecret(as(accountType, get(ADMIN_URL))))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
	}

	@Test
	void ADMIN_전용_API에_헤더가_없으면_401_UNAUTHORIZED다() throws Exception {
		mockMvc.perform(get(ADMIN_URL))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
	}

	// 게이트웨이 Swagger와 헬스체크는 시크릿 없이 온다.
	@ParameterizedTest
	@ValueSource(strings = {"/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"})
	void actuator와_API_문서_경로는_검사하지_않는다(String path) throws Exception {
		mockMvc.perform(as("USER", get(path)).header(InternalAuthTestSupport.HEADER, "wrong"))
			.andExpect(status().isOk());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "short-fake-secret"})
	void 시크릿이_32자_미만이면_필터를_만들지_않고_값을_메시지에_넣지_않는다(String secret) {
		assertThatThrownBy(() -> new InternalAuthFilter(secret, null))
			.isInstanceOf(IllegalStateException.class)
			.hasMessage("INTERNAL_TOKEN_SECRET은 32자 이상이어야 합니다.");
	}

	private MockHttpServletRequestBuilder as(String accountType, MockHttpServletRequestBuilder request) {
		return request.header("X-User-Id", ACCOUNT_UUID).header("X-Account-Type", accountType);
	}

	private MockHttpServletRequestBuilder withSecret(MockHttpServletRequestBuilder request) {
		return request.header(InternalAuthTestSupport.HEADER, InternalAuthTestSupport.SECRET);
	}

	@RestController
	static class TestController {

		@com.nirvana.internalauth.RequireAccountType({com.nirvana.internalauth.AccountType.USER, com.nirvana.internalauth.AccountType.OPERATOR, com.nirvana.internalauth.AccountType.ADMIN})
		@GetMapping(URL)
		ApiResponse<String> account(@LoginAccount CurrentAccount account) {
			return ApiResponse.success(account.accountId().toString());
		}

		@RequireAccountType(AccountType.ADMIN)
		@GetMapping(ADMIN_URL)
		ApiResponse<String> admin() {
			return ApiResponse.success("ok");
		}

		@com.nirvana.internalauth.PublicAccess
		@GetMapping({"/actuator/health", "/v3/api-docs", "/swagger-ui/index.html"})
		String unchecked() {
			return "ok";
		}
	}
}
