package com.example.gifserverv2.domain.auth.entity;

public enum RefreshTokenRevokeReason {
    ROTATED,
    LOGOUT,
    REUSE_DETECTED,
    ROLE_REVOKED
}
