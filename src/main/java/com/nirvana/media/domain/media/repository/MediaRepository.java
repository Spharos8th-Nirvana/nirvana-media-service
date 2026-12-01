package com.nirvana.media.domain.media.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.nirvana.media.domain.media.entity.Media;

public interface MediaRepository extends JpaRepository<Media, Long> {

	// 다건 조회: 파일 여러 개를 한 번의 쿼리로 읽는다. 연결 가능 여부 확인에서 쓴다. (MED-GET-04)
	List<Media> findAllByUuidIn(Collection<UUID> uuids);

	// 다건 조회: 이미 저장된 uuid가 하나라도 있는지 본다. 파일 정보 저장에서 쓴다. (MED-UPL-04)
	boolean existsByUuidIn(Collection<UUID> uuids);
}
