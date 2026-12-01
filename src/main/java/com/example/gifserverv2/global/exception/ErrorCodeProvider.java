package com.example.gifserverv2.global.exception;

/** 응답 본문에 에러 코드(code)를 함께 내려줄 예외가 구현한다. */
public interface ErrorCodeProvider {

    String getCode();
}
