package com.nirvana.media.domain.media.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import com.nirvana.media.domain.media.entity.Media;

import jakarta.persistence.LockModeType;

public interface MediaRepository extends JpaRepository<Media, Long> {

	// 단건 조회: 공개 식별자(uuid)로 파일을 찾는다. 업로드 완료 확인에서 쓴다. (MED-UPL-06)
	Optional<Media> findByUuid(UUID uuid);

	// 다건 조회: 파일 여러 개를 한 번의 쿼리로 읽는다. 연결 가능 여부 확인에서 쓴다. (MED-GET-04)
	List<Media> findAllByUuidIn(Collection<UUID> uuids);

	// 단건 조회: 같은 파일 행을 쓰기 잠금(SELECT ... FOR UPDATE)으로 읽는다. 업로드 완료 상태 변경에서 쓴다.
	// 같은 파일의 완료 요청이 동시에 와도 하나씩 상태를 확인하게 해 UPLOADING → TEMP가 한 번만 성공한다. (MED-UPL-06)
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	Optional<Media> findWithLockByUuid(UUID uuid);
}
