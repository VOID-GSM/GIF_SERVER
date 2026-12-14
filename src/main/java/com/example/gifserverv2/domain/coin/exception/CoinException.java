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
}
