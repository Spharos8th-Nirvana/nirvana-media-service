package com.nirvana.media.domain.media.event;

import com.nirvana.internalauth.AccountType;

// media-lifecycle 연결 대상 종류. POST는 후기를 포함한다. (MED-INT-02)
public enum MediaOwnerType {
	POST,
	TEMPLE,
	PROGRAM;

	// 사찰·프로그램 파일은 운영자·관리자만 붙이고 뗀다.
	public boolean allows(AccountType actorType) {
		return this == POST || actorType == AccountType.OPERATOR || actorType == AccountType.ADMIN;
	}
}
