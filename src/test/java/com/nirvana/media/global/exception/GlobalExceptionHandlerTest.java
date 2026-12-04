package com.nirvana.media.global.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.nirvana.media.global.auth.InternalAuthException;
import com.nirvana.media.global.response.ApiResponse;

import io.micrometer.tracing.Tracer;

// 스프링 없이 GlobalExceptionHandler만 붙여 오류 응답 형식을 확인한다.
class GlobalExceptionHandlerTest {

	private final MockMvc mockMvc = MockMvcBuilders
		.standaloneSetup(new TestController())
		.setControllerAdvice(new GlobalExceptionHandler(noTracer()))
		.build();

	@ParameterizedTest
	@CsvSource({
		"INVALID_INTERNAL_TOKEN, 401, 게이트웨이를 거치지 않은 요청입니다.",
		"UNAUTHORIZED, 401, 로그인이 필요합니다.",
		"FORBIDDEN, 403, 접근 권한이 없습니다."
	})
	void 내부_인증_실패는_사유별_상태코드와_공통_오류_형식을_준다(String reason, int status, String message)
		throws Exception {
		mockMvc.perform(get("/test/internal-auth/" + reason))
			.andExpect(status().is(status))
			.andExpect(content().json("""
				{
				  "success": false,
				  "data": null,
				  "error": { "code": "%s", "message": "%s", "traceId": null }
				}
				""".formatted(reason, message), JsonCompareMode.STRICT));
	}

	// Tracer 빈이 없는 환경: Trace ID는 null이다.
	private static ObjectProvider<Tracer> noTracer() {
		return new DefaultListableBeanFactory().getBeanProvider(Tracer.class);
	}

	@RestController
	static class TestController {

		@GetMapping("/test/internal-auth/{reason}")
		ApiResponse<Void> internalAuth(@PathVariable InternalAuthException.Reason reason) {
			throw new InternalAuthException(reason);
		}
	}
}
