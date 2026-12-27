package com.example.gifserverv2.domain.item.service;

import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.item.dto.request.BuyItemRequest;
import com.example.gifserverv2.domain.item.dto.request.EquipItemsRequest;
import com.example.gifserverv2.domain.item.dto.response.ItemResponse;
import com.example.gifserverv2.domain.item.entity.Item;
import com.example.gifserverv2.domain.item.entity.ItemCategory;
import com.example.gifserverv2.domain.item.entity.UserItem;
import com.example.gifserverv2.domain.item.repository.ItemRepository;
import com.example.gifserverv2.domain.item.repository.UserItemRepository;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;
import java.util.stream.Collectors;
import com.example.gifserverv2.domain.item.dto.response.MyItemResponse;
import com.example.gifserverv2.domain.item.dto.response.GetEquippedItemResponse;
import com.example.gifserverv2.domain.item.dto.response.GetEquippedItemsResponse;
import com.example.gifserverv2.domain.item.dto.response.MyItemsResponse;

@Service
@RequiredArgsConstructor
public class ItemService {

    private static final String USER_ITEM_UNIQUE = "uk_user_item_user_item";

    private final ItemRepository itemRepository;
    private final UserItemRepository userItemRepository;
    private final CoinService coinService;
    private final UserRepository userRepository;
    private final PublicProfileGuard publicProfileGuard;

    @Transactional(readOnly = true)
    public List<ItemResponse> getAllItems(Long userId) {
        List<Item> items = itemRepository.findAll();
        return mapToItemResponses(userId, items);
    }

    @Transactional(readOnly = true)
    public List<ItemResponse> getItemsByCategory(Long userId, ItemCategory category) {
        List<Item> items = itemRepository.findByCategory(category);
        return mapToItemResponses(userId, items);
    }

    @Transactional
    public ItemResponse buyItem(Long userId, BuyItemRequest request) {
        // 보유 확인보다 먼저 코인 계좌를 잠가, 같은 사용자의 동시 구매가 앞선 구매의 커밋 뒤에 보유 여부를 읽게 한다
        coinService.lockAccount(userId);

        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));

        Item item = itemRepository.findById(request.itemId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "존재하지 않는 아이템입니다."));

        if (userItemRepository.existsByUserIdAndItemId(userId, item.getId())) {
            throw alreadyOwned();
        }

        coinService.spend(userId, item.getPrice());

        UserItem userItem = UserItem.builder()
                .user(user)
                .item(item)
                .isEquipped(false)
                .build();
        try {
            userItemRepository.saveAndFlush(userItem);
        } catch (DataIntegrityViolationException e) {
            if (isUserItemDuplicate(e)) {
                throw alreadyOwned();
            }
            throw e;
        }

        return new ItemResponse(
                item.getId(),
                item.getName(),
                item.getItemKey(),
                item.getCategory(),
                item.getPrice(),
                item.isDefault(),
                item.getImageUrl(),
                true,
                false
        );
    }

    @Transactional(readOnly = true)
    public MyItemsResponse getMyItems(Long userId) {
        List<MyItemResponse> items = userItemRepository.findAllByUserIdWithItemRecentFirst(userId).stream()
                .map(MyItemResponse::from)
                .toList();
        Map<ItemCategory, MyItemResponse> equipped = new EnumMap<>(ItemCategory.class);
        items.stream().filter(MyItemResponse::equipped).forEach(item -> equipped.put(item.category(), item));
        return new MyItemsResponse(items, equipped);
    }

    @Transactional(readOnly = true)
    public GetEquippedItemsResponse getEquippedItems(Long userId) {
        publicProfileGuard.requireVisibleUser(userId);
        Map<ItemCategory, GetEquippedItemResponse> equipped = new EnumMap<>(ItemCategory.class);
        userItemRepository.findEquippedItemsByUserId(userId).stream()
                .map(GetEquippedItemResponse::from)
                .forEach(item -> equipped.put(item.category(), item));
        return new GetEquippedItemsResponse(equipped);
    }

    @Transactional
    public List<ItemResponse> equipItems(Long userId, EquipItemsRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."));

        List<UserItem> userItems = userItemRepository.findAllByUserIdWithItem(userId);
        Map<Long, UserItem> userItemMap = userItems.stream()
                .collect(Collectors.toMap(ui -> ui.getItem().getId(), ui -> ui));

        Set<Long> targetEquipIds = new HashSet<>(request.itemIds());

        for (Long itemId : targetEquipIds) {
            if (!userItemMap.containsKey(itemId)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "보유하지 않은 아이템은 장착할 수 없습니다.");
            }
        }

        Map<ItemCategory, Long> categoryEquipCount = new HashMap<>();
        for (Long itemId : targetEquipIds) {
            ItemCategory category = userItemMap.get(itemId).getItem().getCategory();
            if (categoryEquipCount.containsKey(category)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "카테고리당 하나의 아이템만 장착할 수 있습니다.");
            }
            categoryEquipCount.put(category, itemId);
        }

        for (UserItem userItem : userItems) {
            if (targetEquipIds.contains(userItem.getItem().getId())) {
                userItem.equip();
            } else {
                userItem.unequip();
            }
        }

        return getAllItems(userId);
    }

    private static ResponseStatusException alreadyOwned() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "이미 보유한 아이템입니다.");
    }

    private static boolean isUserItemDuplicate(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && violation.getConstraintName() != null
                && violation.getConstraintName().toLowerCase(Locale.ROOT).contains(USER_ITEM_UNIQUE);
    }

    private List<ItemResponse> mapToItemResponses(Long userId, List<Item> items) {
        List<UserItem> userItems = userItemRepository.findAllByUserIdWithItem(userId);

        Map<Long, UserItem> userItemMap = userItems.stream()
                .collect(Collectors.toMap(ui -> ui.getItem().getId(), ui -> ui));

        return items.stream().map(item -> {
            UserItem userItem = userItemMap.get(item.getId());
            boolean isOwned = userItem != null;
            boolean isEquipped = isOwned && userItem.isEquipped();

            return new ItemResponse(
                    item.getId(),
                    item.getName(),
                    item.getItemKey(),
                    item.getCategory(),
                    item.getPrice(),
                    item.isDefault(),
                    item.getImageUrl(),
                    isOwned,
                    isEquipped
            );
        }).collect(Collectors.toList());
    }
}