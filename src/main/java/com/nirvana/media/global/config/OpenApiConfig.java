package com.nirvana.media.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.nirvana.media.global.auth.InternalAuthFilter;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

// Swagger 화면 설정. 화면의 Authorize 버튼에서 Gateway 인증 헤더 3개를 넣고 API를 호출할 수 있게 한다.
@Configuration
public class OpenApiConfig {

	private static final String INTERNAL_TOKEN_HEADER = InternalAuthFilter.INTERNAL_TOKEN;
	private static final String USER_ID_HEADER = InternalAuthFilter.USER_ID;
	private static final String ACCOUNT_TYPE_HEADER = InternalAuthFilter.ACCOUNT_TYPE;

	@Bean
	public OpenAPI mediaOpenApi() {
		return new OpenAPI()
			.info(new Info()
				.title("미디어 서비스 API")
				.description("파일 정보 저장, 파일 정보 조회, 연결 가능 여부 확인 API. "
					+ "인증 헤더는 Gateway가 JWT를 검증한 뒤 넣어 준다. 로컬에서는 Authorize 버튼으로 직접 넣는다.")
				.version("v1"))
			.components(new Components()
				.addSecuritySchemes(INTERNAL_TOKEN_HEADER,
					headerScheme(INTERNAL_TOKEN_HEADER, "게이트웨이와 같은 내부 시크릿 (INTERNAL_TOKEN_SECRET)"))
				.addSecuritySchemes(USER_ID_HEADER, headerScheme(USER_ID_HEADER, "계정 UUID (36자 표준 형식)"))
				.addSecuritySchemes(ACCOUNT_TYPE_HEADER, headerScheme(ACCOUNT_TYPE_HEADER, "USER, OPERATOR, ADMIN 중 하나")))
			// 세 헤더를 함께 보내야 하므로 요구사항 하나에 모두 넣는다.
			.addSecurityItem(new SecurityRequirement()
				.addList(INTERNAL_TOKEN_HEADER).addList(USER_ID_HEADER).addList(ACCOUNT_TYPE_HEADER));
	}

	private static SecurityScheme headerScheme(String headerName, String description) {
		return new SecurityScheme()
			.type(SecurityScheme.Type.APIKEY)
			.in(SecurityScheme.In.HEADER)
			.name(headerName)
			.description(description);
	}
}
