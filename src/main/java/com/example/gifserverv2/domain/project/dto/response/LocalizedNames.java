package com.example.gifserverv2.domain.project.dto.response;

import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.user.entity.UserEntity;

import java.util.Map;

// 요청 언어로 고른 프로젝트명·팀명·팀원 이름. memberNames(userId → 표기)에 없는 팀원은 원문 이름을 쓴다.
public record LocalizedNames(String name, String teamName, Map<Long, String> memberNames) {

    public LocalizedNames {
        memberNames = Map.copyOf(memberNames);
    }

    public static LocalizedNames original(Project project) {
        return new LocalizedNames(project.getName(), project.getTeamName(), Map.of());
    }

    // 사용자를 찾을 수 없으면 null
    public String memberName(UserEntity user) {
        if (user == null) {
            return null;
        }
        String localized = memberNames.get(user.getId());
        return localized != null ? localized : user.getName();
    }
}
