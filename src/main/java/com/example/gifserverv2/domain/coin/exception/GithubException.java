package com.example.gifserverv2.domain.coin.exception;

import com.example.gifserverv2.global.exception.ErrorCodeProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class GithubException extends ResponseStatusException implements ErrorCodeProvider {

    private final GithubErrorCode errorCode;

    private GithubException(GithubErrorCode errorCode, String message, Throwable cause) {
        super(HttpStatus.BAD_GATEWAY, message, cause);
        this.errorCode = errorCode;
    }

    @Override
    public String getCode() {
        return errorCode.name();
    }

    public static GithubException tokenExpired(Throwable cause) {
        return new GithubException(GithubErrorCode.GITHUB_TOKEN_EXPIRED,
                "GitHub 연동이 만료되었습니다. GitHub 계정을 다시 연동해 주세요.", cause);
    }

    public static GithubException rateLimited(Throwable cause) {
        return new GithubException(GithubErrorCode.GITHUB_RATE_LIMITED,
                "GitHub API 호출 한도를 초과했습니다. 잠시 후 다시 시도해 주세요.", cause);
    }

    public static GithubException fetchFailed(Throwable cause) {
        return new GithubException(GithubErrorCode.GITHUB_UNAVAILABLE,
                "GitHub에서 커밋 정보를 가져오지 못했습니다. 잠시 후 다시 시도해 주세요.", cause);
    }

    public static GithubException connectionFailed(Throwable cause) {
        return new GithubException(GithubErrorCode.GITHUB_UNAVAILABLE,
                "GitHub 서버와 통신에 실패했습니다. 잠시 후 다시 시도해 주세요.", cause);
    }
}
