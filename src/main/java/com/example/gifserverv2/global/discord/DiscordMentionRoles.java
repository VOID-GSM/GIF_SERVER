package com.example.gifserverv2.global.discord;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@Component
public class DiscordMentionRoles {

    private final Map<Integer, List<String>> gradeRoleIds;
    private final List<String> teacherRoleIds;

    public DiscordMentionRoles(
            @Value("${app.discord.role.grade1:}") String grade1RoleIds,
            @Value("${app.discord.role.grade2:}") String grade2RoleIds,
            @Value("${app.discord.role.teacher:}") String teacherRoleIds
    ) {
        this.gradeRoleIds = Map.of(1, parse(grade1RoleIds), 2, parse(grade2RoleIds));
        this.teacherRoleIds = parse(teacherRoleIds);
    }

    public List<String> gradeRoleIds(int grade) {
        return gradeRoleIds.getOrDefault(grade, List.of());
    }

    public List<String> teacherRoleIds() {
        return teacherRoleIds;
    }

    private static List<String> parse(String roleIds) {
        if (roleIds == null) {
            return List.of();
        }
        return Arrays.stream(roleIds.split(","))
                .map(String::trim)
                .filter(id -> id.matches("\\d+"))
                .toList();
    }
}
