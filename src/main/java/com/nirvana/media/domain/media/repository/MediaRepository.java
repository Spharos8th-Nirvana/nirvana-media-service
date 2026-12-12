package com.nirvana.media.domain.media.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nirvana.media.domain.media.entity.Media;

public interface MediaRepository extends JpaRepository<Media, Long> {

	// 다건 조회: 파일 여러 개를 한 번의 쿼리로 읽는다. 파일 정보 저장과 연결 가능 여부 확인에서 쓴다. (MED-UPL-04, MED-GET-04)
	List<Media> findAllByUuidIn(Collection<UUID> uuids);

	// 단건 조회: 삭제 표시되지 않은 파일 하나를 읽는다. 관리자 파일 정보 조회에서 쓴다. (MED-GET-02)
	Optional<Media> findByUuidAndDeletedFalse(UUID uuid);
}
