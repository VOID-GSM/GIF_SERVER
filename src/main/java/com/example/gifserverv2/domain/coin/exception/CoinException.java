package com.example.gifserverv2.domain.coin.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class CoinException extends ResponseStatusException {

    public CoinException(HttpStatus status, String message) {
        super(status, message);
    }

    public static CoinException insufficientBalance() {
        return new CoinException(HttpStatus.BAD_REQUEST, "코인이 부족합니다.");
    }

    public static CoinException githubNotLinked() {
        return new CoinException(HttpStatus.CONFLICT,
                "연동된 GitHub 계정이 없습니다. 마이페이지에서 GitHub 아이디를 먼저 등록해 주세요.");
    }
}
