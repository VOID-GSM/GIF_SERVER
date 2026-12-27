package com.example.gifserverv2.domain.user.controller;

import com.example.gifserverv2.domain.item.dto.response.GetEquippedItemsResponse;
import com.example.gifserverv2.domain.item.service.ItemService;
import com.example.gifserverv2.domain.retrospective.dto.response.ListRetrospectiveResponse;
import com.example.gifserverv2.domain.retrospective.service.RetrospectiveService;
import com.example.gifserverv2.domain.user.dto.response.UserProfileResponse;
import com.example.gifserverv2.domain.user.service.MypageService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "사용자 프로필", description = "다른 사용자의 공개 프로필·활동 기록·장착 Thyn 아이템을 조회한다. 활동 기록을 뺀 나머지는 로그인한 사용자라면 외부 사용자도 호출할 수 있다.")
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserProfileController {

    private final MypageService mypageService;
    private final RetrospectiveService retrospectiveService;
    private final ItemService itemService;

    @Operation(summary = "공개 프로필 조회", description = """
            프로젝트 팀원·댓글 작성자 등 다른 사용자의 프로필을 조회한다. 마이페이지 응답에서 `email`, `customProfileImage`를 빼고 `accountType`을 더한 형태이며,
            프로필 이미지와 팀 정렬 규칙(팀장인 팀 먼저)은 마이페이지와 같다.
            학생(`STUDENT`)·외부 사용자(`EXTERNAL`) 계정을 조회할 수 있다. 외부 사용자 계정은 `studentNumber`·`grade`·`classNo`가 null, `teams`가 빈 배열이다.
            외부 사용자가 학생 프로필을 조회하면 `studentNumber`·`classNo`는 null로 나간다(이름·학년·팀은 그대로).
            선생님 계정은 존재 여부를 드러내지 않도록 없는 사용자와 같이 404를 반환한다.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "404", description = "없는 사용자이거나 선생님 계정")
    })
    @GetMapping("/{userId:\\d+}/profile")
    public UserProfileResponse getProfile(@AuthenticationPrincipal AuthenticatedUser user,
                                          @Parameter(description = "조회할 사용자 ID", example = "12") @PathVariable Long userId) {
        return mypageService.getProfile(userId, user);
    }

    @Operation(summary = "다른 사용자의 활동 기록 목록", description = """
            그 사용자가 쓴 전체 공개(`PUBLIC`) 활동 기록을 최신순으로 페이지로 반환한다. `page`(0부터), `size`로 페이지를 지정한다. 정렬은 항상 최신순이라 `sort`는 무시한다. 응답 형태는 `GET /api/retrospective`와 같다.
            본인이 조회하면 `GET /api/retrospective?mine=true`처럼 비공개 기록도 함께 준다. 임시 저장 기록은 나오지 않는다.
            재학생·선생님만 호출할 수 있고 외부 사용자는 403(활동 기록 목록·상세와 같다). 조회 대상 규칙은 공개 프로필과 같아, 없는 사용자와 선생님 계정은 404.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공. 기록이 없으면 빈 페이지"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "403", description = "외부 사용자"),
            @ApiResponse(responseCode = "404", description = "없는 사용자이거나 선생님 계정")
    })
    @GetMapping("/{userId:\\d+}/retrospectives")
    public Page<ListRetrospectiveResponse> getRetrospectives(@AuthenticationPrincipal AuthenticatedUser user,
                                                             @Parameter(description = "조회할 사용자 ID", example = "12") @PathVariable Long userId,
                                                             @ParameterObject Pageable pageable) {
        return retrospectiveService.getUserList(user.userId(), userId, pageable);
    }

    @Operation(summary = "다른 사용자의 장착 Thyn 아이템", description = """
            그 사용자가 장착한 아이템을 카테고리별로 반환한다. 각 아이템은 띤을 그리는 데 필요한 `itemId`·`name`·`category`·`imageUrl`만 담고, 가격·구매 시각·보유 아이템 목록·코인은 주지 않는다.
            로그인한 사용자라면 외부 사용자도 호출할 수 있다. 조회 대상 규칙은 공개 프로필과 같아, 없는 사용자와 선생님 계정은 404.""")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "조회 성공. 장착한 아이템이 없으면 `equipped`가 빈 객체"),
            @ApiResponse(responseCode = "401", description = "로그인하지 않음"),
            @ApiResponse(responseCode = "404", description = "없는 사용자이거나 선생님 계정")
    })
    @GetMapping("/{userId:\\d+}/items/equipped")
    public GetEquippedItemsResponse getEquippedItems(@Parameter(description = "조회할 사용자 ID", example = "12") @PathVariable Long userId) {
        return itemService.getEquippedItems(userId);
    }
}
