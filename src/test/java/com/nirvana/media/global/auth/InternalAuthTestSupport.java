package com.nirvana.media.global.auth;

// 웹 테스트가 함께 쓰는 가짜 내부 시크릿. 실제 서버 값이 아니다.
public final class InternalAuthTestSupport {

	public static final String HEADER = "X-Internal-Token";
	public static final String SECRET = "test-only-fake-internal-token-secret-0000";
	public static final String SECRET_PROPERTY = "INTERNAL_TOKEN_SECRET=" + SECRET;

	private InternalAuthTestSupport() {
	}
}
