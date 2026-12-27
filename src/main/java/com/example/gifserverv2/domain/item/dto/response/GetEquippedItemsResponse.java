package com.example.gifserverv2.domain.item.dto.response;

import com.example.gifserverv2.domain.item.entity.ItemCategory;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.Map;

@Schema(description = "다른 사용자가 장착한 Thyn 아이템")
public record GetEquippedItemsResponse(
        @Schema(description = "현재 장착 중인 아이템 (카테고리 → 아이템). 장착한 카테고리만 들어 있다")
        Map<ItemCategory, GetEquippedItemResponse> equipped
) {
}
