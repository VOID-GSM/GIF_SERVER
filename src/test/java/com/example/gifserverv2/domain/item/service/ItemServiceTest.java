package com.example.gifserverv2.domain.item.service;

import com.example.gifserverv2.domain.coin.entity.CoinAccount;
import com.example.gifserverv2.domain.coin.exception.CoinException;
import com.example.gifserverv2.domain.coin.repository.CoinAccountRepository;
import com.example.gifserverv2.domain.coin.service.CoinAccountOpener;
import com.example.gifserverv2.domain.coin.service.CoinService;
import com.example.gifserverv2.domain.item.dto.request.BuyItemRequest;
import com.example.gifserverv2.domain.item.dto.request.EquipItemsRequest;
import com.example.gifserverv2.domain.item.dto.response.GetEquippedItemsResponse;
import com.example.gifserverv2.domain.item.dto.response.MyItemsResponse;
import com.example.gifserverv2.domain.item.entity.Item;
import com.example.gifserverv2.domain.item.entity.ItemCategory;
import com.example.gifserverv2.domain.item.entity.UserItem;
import com.example.gifserverv2.domain.item.repository.ItemRepository;
import com.example.gifserverv2.domain.item.repository.UserItemRepository;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.domain.user.service.PublicProfileGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
@Import({ItemService.class, CoinService.class, CoinAccountOpener.class, PublicProfileGuard.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ItemServiceTest {

    @Autowired ItemService itemService;
    @Autowired UserRepository userRepository;
    @Autowired ItemRepository itemRepository;
    @Autowired UserItemRepository userItemRepository;
    @Autowired CoinAccountRepository coinAccountRepository;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new UserEntity("s1203@gsm.hs.kr", "김학생", "1203", Role.USER, "1")).getId();
        CoinAccount account = CoinAccount.open(userId);
        account.addCoin(10000);
        coinAccountRepository.save(account);
    }

    @AfterEach
    void tearDown() {
        userItemRepository.deleteAll();
        itemRepository.deleteAll();
        coinAccountRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void 구매한_아이템은_구매시각이_채워지고_최신순으로_조회된다() {
        Item first = saveItem("first", ItemCategory.values()[0]);
        Item second = saveItem("second", ItemCategory.values()[ItemCategory.values().length > 1 ? 1 : 0]);

        itemService.buyItem(userId, new BuyItemRequest(first.getId()));
        itemService.buyItem(userId, new BuyItemRequest(second.getId()));

        MyItemsResponse result = itemService.getMyItems(userId);

        assertThat(result.items()).hasSize(2);
        assertThat(result.items()).allSatisfy(item -> assertThat(item.purchasedAt()).isNotNull());
        // 나중에 산 아이템이 먼저 나온다
        assertThat(result.items().get(0).itemId()).isEqualTo(second.getId());
        assertThat(result.items().get(1).itemId()).isEqualTo(first.getId());
        assertThat(result.equipped()).isEmpty();
    }

    @Test
    void 장착한_아이템은_카테고리별로_equipped에_담긴다() {
        Item item = saveItem("hat", ItemCategory.values()[0]);
        itemService.buyItem(userId, new BuyItemRequest(item.getId()));
        itemService.equipItems(userId, new EquipItemsRequest(List.of(item.getId())));

        MyItemsResponse result = itemService.getMyItems(userId);

        assertThat(result.items()).singleElement().satisfies(i -> assertThat(i.equipped()).isTrue());
        assertThat(result.equipped()).containsOnlyKeys(item.getCategory());
        assertThat(result.equipped().get(item.getCategory()).itemId()).isEqualTo(item.getId());
    }

    @Test
    void 다른_사용자의_장착_아이템은_장착한_것만_카테고리별로_준다() {
        Item worn = saveItem("hat", ItemCategory.values()[0]);
        Item owned = saveItem("glasses", ItemCategory.values()[ItemCategory.values().length > 1 ? 1 : 0]);
        itemService.buyItem(userId, new BuyItemRequest(worn.getId()));
        itemService.buyItem(userId, new BuyItemRequest(owned.getId()));
        itemService.equipItems(userId, new EquipItemsRequest(List.of(worn.getId())));

        GetEquippedItemsResponse result = itemService.getEquippedItems(userId);

        assertThat(result.equipped()).containsOnlyKeys(worn.getCategory());
        assertThat(result.equipped().get(worn.getCategory()).itemId()).isEqualTo(worn.getId());
    }

    @Test
    void 장착한_아이템이_없으면_equipped가_비어_있다() {
        assertThat(itemService.getEquippedItems(userId).equipped()).isEmpty();
    }

    @Test
    void 없는_사용자나_선생님의_장착_아이템은_404다() {
        Long teacherId = userRepository.save(new UserEntity("t@gsm.hs.kr", "선생님", null, Role.ADMIN, null)).getId();

        for (Long target : List.of(teacherId, 999_999L)) {
            assertThatThrownBy(() -> itemService.getEquippedItems(target))
                    .isInstanceOfSatisfying(ResponseStatusException.class,
                            e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
        }
    }

    @Test
    void 구매하면_코인_계좌와_사용자_잔액이_함께_줄어든다() {
        Item item = saveItem("hat", ItemCategory.values()[0]);

        itemService.buyItem(userId, new BuyItemRequest(item.getId()));

        assertThat(coinBalanceOf(userId)).isEqualTo(9900);
        assertThat(userRepository.findById(userId).orElseThrow().getCoinBalance()).isEqualTo(9900);
    }

    @Test
    void 코인이_부족하면_400이고_잔액과_보유_아이템이_그대로다() {
        Item item = itemRepository.save(Item.builder()
                .name("crown")
                .itemKey("crown")
                .category(ItemCategory.values()[0])
                .price(20000)
                .isDefault(false)
                .imageUrl("https://files/items/crown.png")
                .build());

        assertThatThrownBy(() -> itemService.buyItem(userId, new BuyItemRequest(item.getId())))
                .isInstanceOf(CoinException.class)
                .hasMessageContaining("400");

        assertThat(coinBalanceOf(userId)).isEqualTo(10000);
        assertThat(userItemRepository.count()).isZero();
    }

    @Test
    void 이미_보유한_아이템을_다시_사면_400이고_코인이_빠지지_않는다() {
        Item item = saveItem("hat", ItemCategory.values()[0]);
        itemService.buyItem(userId, new BuyItemRequest(item.getId()));

        assertThatThrownBy(() -> itemService.buyItem(userId, new BuyItemRequest(item.getId())))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));

        assertThat(coinBalanceOf(userId)).isEqualTo(9900);
        assertThat(userItemRepository.count()).isEqualTo(1);
    }

    @Test
    void 같은_아이템을_동시에_사도_한_번만_결제되고_한_행만_생긴다() throws Exception {
        Item item = saveItem("hat", ItemCategory.values()[0]);
        int threads = 5;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        List<Future<Boolean>> results = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                Callable<Boolean> purchase = () -> {
                    start.await();
                    try {
                        itemService.buyItem(userId, new BuyItemRequest(item.getId()));
                        return true;
                    } catch (ResponseStatusException e) {
                        assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        return false;
                    }
                };
                results.add(executor.submit(purchase));
            }
            start.countDown();
            int succeeded = 0;
            for (Future<Boolean> result : results) {
                if (result.get(30, TimeUnit.SECONDS)) {
                    succeeded++;
                }
            }

            assertThat(succeeded).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
        assertThat(coinBalanceOf(userId)).isEqualTo(9900);
        assertThat(userItemRepository.count()).isEqualTo(1);
        assertThat(itemService.getAllItems(userId)).hasSize(1);
    }

    @Test
    void 같은_사용자와_아이템의_보유_행은_DB에서_하나만_허용한다() {
        Item item = saveItem("hat", ItemCategory.values()[0]);
        UserEntity user = userRepository.findById(userId).orElseThrow();
        userItemRepository.saveAndFlush(UserItem.builder().user(user).item(item).isEquipped(false).build());

        assertThatThrownBy(() -> userItemRepository.saveAndFlush(
                UserItem.builder().user(user).item(item).isEquipped(false).build()))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("UK_USER_ITEM_USER_ITEM");
    }

    @Test
    void 보유한_아이템이_없으면_빈_결과를_반환한다() {
        MyItemsResponse result = itemService.getMyItems(userId);

        assertThat(result.items()).isEmpty();
        assertThat(result.equipped()).isEmpty();
    }

    private int coinBalanceOf(Long userId) {
        return coinAccountRepository.findAll().stream()
                .filter(account -> account.getUserId().equals(userId))
                .findFirst()
                .orElseThrow()
                .getBalance();
    }

    private Item saveItem(String key, ItemCategory category) {
        return itemRepository.save(Item.builder()
                .name(key)
                .itemKey(key)
                .category(category)
                .price(100)
                .isDefault(false)
                .imageUrl("https://files/items/" + key + ".png")
                .build());
    }
}