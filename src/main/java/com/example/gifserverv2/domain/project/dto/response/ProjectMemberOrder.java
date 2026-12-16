package com.example.gifserverv2.domain.project.dto.response;

import com.example.gifserverv2.domain.project.entity.ProjectMember;
import com.example.gifserverv2.domain.user.entity.ClientRole;
import com.example.gifserverv2.domain.user.entity.UserEntity;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

final class ProjectMemberOrder {

    private ProjectMemberOrder() {
    }

    static List<ProjectMember> sort(List<ProjectMember> members, Map<Long, UserEntity> userMap) {
        Comparator<ProjectMember> order = Comparator
                .comparing((ProjectMember m) -> m.getRole() != ClientRole.LEADER)
                .thenComparing(m -> studentNumber(userMap.get(m.getUserId())),
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(ProjectMember::getUserId, Comparator.nullsLast(Comparator.naturalOrder()));
        return members.stream().sorted(order).toList();
    }

    private static String studentNumber(UserEntity user) {
        if (user == null || user.getStudentNumber() == null || user.getStudentNumber().isBlank()) {
            return null;
        }
        return user.getStudentNumber();
    }
}
