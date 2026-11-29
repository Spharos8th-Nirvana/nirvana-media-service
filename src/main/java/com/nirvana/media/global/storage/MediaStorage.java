package com.nirvana.media.global.storage;

import java.util.Optional;

// 파일 저장소(S3) 연동. 미디어 서비스는 파일 바이트를 중계하지 않고, 클라이언트가 업로드 URL로 저장소에 직접 올린다.
public interface MediaStorage {

	// 업로드 URL 발급: storageKey 자리에 지정한 형식·크기의 파일만 올릴 수 있는 Presigned PUT URL을 만든다. (MED-UPL-01, MED-NFR-02)
	PresignedUpload createUploadUrl(String storageKey, String contentType, long contentLength);

	// 단건 조회: 올라온 파일의 크기·형식을 읽는다. 파일이 없으면 빈 값이다. 업로드 완료 확인에서 쓴다. (MED-UPL-06)
	Optional<StoredObject> findObject(String storageKey);

	// 파일을 지운다. 이미 없는 파일이어도 오류가 아니다. 정리 배치에서 쓴다. (MED-DEL-02, MED-DEL-03)
	void deleteObject(String storageKey);
}
