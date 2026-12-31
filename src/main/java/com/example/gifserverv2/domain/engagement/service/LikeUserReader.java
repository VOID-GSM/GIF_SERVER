package com.example.gifserverv2.domain.engagement.service;

import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserPageResponse;
import com.example.gifserverv2.domain.engagement.dto.response.GetLikeUserResponse;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class LikeUserReader {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 50;

    private final UserRepository userRepository;

    public static Pageable pageOf(Integer page, Integer size) {
        int safePage = Math.max(page == null ? 1 : page, 1) - 1;
        int safeSize = Math.min(Math.max(size == null ? DEFAULT_PAGE_SIZE : size, 1), MAX_PAGE_SIZE);
        return PageRequest.of(safePage, safeSize);
    }

    public <T> GetLikeUserPageResponse read(Page<T> likes, Function<T, Long> userIdOf, Function<T, Instant> likedAtOf) {
        List<Long> userIds = likes.getContent().stream().map(userIdOf).distinct().toList();
        Map<Long, UserEntity> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, user -> user));
        List<GetLikeUserResponse> content = likes.getContent().stream()
                .map(like -> GetLikeUserResponse.of(userIdOf.apply(like), users.get(userIdOf.apply(like)), likedAtOf.apply(like)))
                .toList();
        return GetLikeUserPageResponse.of(content, likes);
    }
}
