package com.example.gifserverv2.domain.retrospective.dto.request;

public enum RetrospectiveSort {
    LATEST,
    OLDEST,
    LIKE,
    /** 웹이 LIKE로 바뀔 때까지 남겨 둔다. LIKE와 같다 (#528) */
    @Deprecated
    BOOKMARK
}
