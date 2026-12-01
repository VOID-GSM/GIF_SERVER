package com.example.gifserverv2.global.discord;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;

@Component
public class DiscordMentionRoles {

    private final Map<Integer, String> gradeRoleIds;
    private final String teacherRoleId;

    public DiscordMentionRoles(
            @Value("${app.discord.role.grade1:}") String grade1RoleId,
            @Value("${app.discord.role.grade2:}") String grade2RoleId,
            @Value("${app.discord.role.teacher:}") String teacherRoleId
    ) {
        this.gradeRoleIds = Map.of(1, grade1RoleId, 2, grade2RoleId);
        this.teacherRoleId = teacherRoleId;
    }

    public Optional<String> gradeRoleId(int grade) {
        return Optional.ofNullable(gradeRoleIds.get(grade)).filter(id -> !id.isBlank());
    }

    public Optional<String> teacherRoleId() {
        return Optional.of(teacherRoleId).filter(id -> !id.isBlank());
    }
}
