package com.nirvana.media.global.storage;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

// S3 연결 설정(media.s3.*). 로컬(LocalStack)과 실제 S3는 이 값만 다르고 코드는 같다.
// endpoint가 비어 있으면 AWS 기본 주소로, 자격 증명이 비어 있으면 AWS 기본 자격 증명 체인(환경변수, IAM Role 등)으로 접속한다.
@Validated
@ConfigurationProperties("media.s3")
public record S3Properties(
	@NotBlank String bucket,
	@NotBlank String region,
	URI endpoint,
	boolean pathStyleAccess,
	String accessKey,
	String secretKey,
	// 업로드 URL 유효기간. 짧게 둔다. (MED-NFR-02)
	@NotNull Duration presignDuration
) {

	public boolean hasStaticCredentials() {
		return accessKey != null && !accessKey.isBlank() && secretKey != null && !secretKey.isBlank();
	}
}
