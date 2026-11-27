package com.nirvana.media.global.storage;

import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;

// MediaStorage의 S3 구현. 로컬은 LocalStack, 운영은 실제 S3로 같은 코드를 쓴다(주소는 S3Properties).
@Component
@RequiredArgsConstructor
public class S3MediaStorage implements MediaStorage {

	private final S3Client s3Client;
	private final S3Presigner s3Presigner;
	private final S3Properties properties;

	// Content-Type과 Content-Length를 서명에 넣어, 다른 형식이나 다른 크기로 올리면 S3가 거절하게 한다. (MED-NFR-02)
	@Override
	public PresignedUpload createUploadUrl(String storageKey, String contentType, long contentLength) {
		PutObjectRequest putObjectRequest = PutObjectRequest.builder()
			.bucket(properties.bucket())
			.key(storageKey)
			.contentType(contentType)
			.contentLength(contentLength)
			.build();
		PresignedPutObjectRequest presigned = s3Presigner.presignPutObject(request -> request
			.signatureDuration(properties.presignDuration())
			.putObjectRequest(putObjectRequest));
		return new PresignedUpload(presigned.url().toString(), presigned.expiration());
	}

	@Override
	public Optional<StoredObject> findObject(String storageKey) {
		try {
			HeadObjectResponse head = s3Client.headObject(request -> request
				.bucket(properties.bucket())
				.key(storageKey));
			return Optional.of(new StoredObject(head.contentLength(), head.contentType()));
		} catch (S3Exception exception) {
			// HEAD 응답은 본문이 없어 오류 종류 대신 404 상태코드로 "파일 없음"을 판단한다.
			if (exception.statusCode() == HttpStatus.NOT_FOUND.value()) {
				return Optional.empty();
			}
			throw exception;
		}
	}

	@Override
	public void deleteObject(String storageKey) {
		s3Client.deleteObject(request -> request
			.bucket(properties.bucket())
			.key(storageKey));
	}
}
