package com.example.gifserverv2.global.discord;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiscordMentionRolesTest {

    @Test
    void 쉼표로_구분한_서버별_역할_ID를_모두_읽는다() {
        DiscordMentionRoles roles = new DiscordMentionRoles("1491385820509376624, 1079992043805360170", "222", "333,444");

        assertThat(roles.gradeRoleIds(1)).containsExactly("1491385820509376624", "1079992043805360170");
        assertThat(roles.gradeRoleIds(2)).containsExactly("222");
        assertThat(roles.teacherRoleIds()).containsExactly("333", "444");
    }

    @Test
    void 비어_있거나_숫자가_아닌_값은_건너뛴다() {
        DiscordMentionRoles roles = new DiscordMentionRoles("", " , abc,111", null);

        assertThat(roles.gradeRoleIds(1)).isEmpty();
        assertThat(roles.gradeRoleIds(2)).containsExactly("111");
        assertThat(roles.teacherRoleIds()).isEmpty();
        assertThat(roles.gradeRoleIds(3)).isEmpty();
    }
}
