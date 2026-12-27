package com.example.gifserverv2.domain.item.dto.response;

import com.example.gifserverv2.domain.item.entity.Item;
import com.example.gifserverv2.domain.item.entity.ItemCategory;
import com.example.gifserverv2.domain.item.entity.UserItem;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "다른 사용자가 장착한 Thyn 아이템. 띤을 그리는 데 필요한 값만 담는다")
public record GetEquippedItemResponse(
        @Schema(description = "아이템 ID", example = "3") Long itemId,
        @Schema(description = "아이템 이름") String name,
        @Schema(description = "카테고리") ItemCategory category,
        @Schema(description = "이미지 URL") String imageUrl
) {
    public static GetEquippedItemResponse from(UserItem userItem) {
        Item item = userItem.getItem();
        return new GetEquippedItemResponse(item.getId(), item.getName(), item.getCategory(), item.getImageUrl());
    }
}
