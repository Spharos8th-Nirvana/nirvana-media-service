package com.nirvana.media.global.storage;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

// S3Client(조회·삭제)와 S3Presigner(업로드 URL 서명)를 만든다. 둘 다 같은 주소·리전·자격 증명을 쓴다.
@Configuration
@EnableConfigurationProperties(S3Properties.class)
public class S3Config {

	@Bean
	public S3Client s3Client(S3Properties properties) {
		var builder = S3Client.builder()
			.region(Region.of(properties.region()))
			.credentialsProvider(credentialsProvider(properties))
			.forcePathStyle(properties.pathStyleAccess());
		if (properties.endpoint() != null) {
			builder.endpointOverride(properties.endpoint());
		}
		return builder.build();
	}

	@Bean
	public S3Presigner s3Presigner(S3Properties properties) {
		var builder = S3Presigner.builder()
			.region(Region.of(properties.region()))
			.credentialsProvider(credentialsProvider(properties))
			.serviceConfiguration(S3Configuration.builder()
				.pathStyleAccessEnabled(properties.pathStyleAccess())
				.build());
		if (properties.endpoint() != null) {
			builder.endpointOverride(properties.endpoint());
		}
		return builder.build();
	}

	// 고정 키는 LocalStack용 로컬 기본값만 넣는다. 운영은 키를 비워 IAM Role 등 기본 자격 증명 체인을 쓴다.
	private static AwsCredentialsProvider credentialsProvider(S3Properties properties) {
		if (properties.hasStaticCredentials()) {
			return StaticCredentialsProvider.create(
				AwsBasicCredentials.create(properties.accessKey(), properties.secretKey()));
		}
		return DefaultCredentialsProvider.builder().build();
	}
}
