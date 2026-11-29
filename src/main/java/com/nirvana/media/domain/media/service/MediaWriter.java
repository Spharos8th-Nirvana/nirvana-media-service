package com.nirvana.media.domain.media.service;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.nirvana.media.domain.media.entity.Media;
import com.nirvana.media.domain.media.repository.MediaRepository;
import com.nirvana.media.global.exception.BusinessException;
import com.nirvana.media.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

// 파일 상태 변경 중 DB 트랜잭션이 필요한 부분만 맡는다. MediaService가 저장소(S3) 확인을 끝낸 뒤 부른다.
// S3 요청(네트워크)을 하는 동안 DB 트랜잭션을 붙잡지 않으려고 트랜잭션을 여기로 뺐다.
// MediaService 안의 메서드로 두면 같은 클래스 안 호출이라 @Transactional이 걸리지 않아(self-invocation) 클래스를 나눴다.
@Component
@RequiredArgsConstructor
public class MediaWriter {

	private final MediaRepository mediaRepository;

	// 파일 행을 잠근 채 다시 읽고 UPLOADING → TEMP로 바꾼다. 변경 내용은 트랜잭션이 끝날 때 저장된다. (MED-UPL-06)
	// 잠근 뒤 Entity가 상태를 다시 확인하므로, 같은 파일의 완료 요청이 동시에 와도 하나만 성공하고 나머지는 409다.
	@Transactional
	public Media completeUpload(UUID mediaUuid, UUID uploaderUuid) {
		Media media = mediaRepository.findWithLockByUuid(mediaUuid)
			.orElseThrow(() -> new BusinessException(ErrorCode.MEDIA_NOT_FOUND));
		media.completeUpload(uploaderUuid);
		return media;
	}
}
