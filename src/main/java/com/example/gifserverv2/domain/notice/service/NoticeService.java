package com.example.gifserverv2.domain.notice.service;

import com.example.gifserverv2.domain.notice.dto.request.CreateNoticeRequest;
import com.example.gifserverv2.domain.notice.dto.response.DetailNoticeResponse;
import com.example.gifserverv2.domain.notice.dto.response.GetNoticeTeacherResponse;
import com.example.gifserverv2.domain.notice.dto.response.ListNoticeResponse;
import com.example.gifserverv2.domain.notice.entity.Notice;
import com.example.gifserverv2.domain.notice.exception.NoticeException;
import com.example.gifserverv2.domain.notice.repository.NoticeRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.discord.DiscordMentionRoles;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.MessageEmbed;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.awt.Color;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NoticeService {

    private static final int TITLE_MAX_LENGTH = 100;
    private static final int CONTENT_MAX_LENGTH = 2000;
    private static final Color NOTICE_EMBED_COLOR = new Color(0xF3EC67);
    private static final String ALL_TEACHERS_LABEL = "선생님 전체";
    private static final Comparator<GetNoticeTeacherResponse> TEACHER_ORDER =
            Comparator.comparing(GetNoticeTeacherResponse::name).thenComparing(GetNoticeTeacherResponse::userId);

    private final NoticeRepository noticeRepository;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final NoticeNotifier noticeNotifier;
    private final DiscordMentionRoles discordMentionRoles;

    @Transactional
    public Long createNotice(AuthenticatedUser user, CreateNoticeRequest request) {
        boolean tagAllTeachers = Boolean.TRUE.equals(request.tagAllTeachers());
        List<Long> taggedTeacherIds = request.taggedTeacherIds() != null ? request.taggedTeacherIds() : List.of();
        if (tagAllTeachers && !taggedTeacherIds.isEmpty()) {
            throw NoticeException.conflictingTeacherTags();
        }
        boolean teacherOnly = Boolean.TRUE.equals(request.teacherOnly());
        if (teacherOnly && (!isEmpty(request.targetGrades()) || !isEmpty(request.targetProjectIds()))) {
            throw NoticeException.teacherOnlyWithStudentTarget();
        }
        List<UserEntity> taggedTeachers = tagAllTeachers
                ? findTaggableTeachers(user.userId())
                : loadTaggedTeachers(user.userId(), taggedTeacherIds);

        Notice notice = Notice.builder()
                .title(request.title())
                .content(request.content())
                .createdByUserId(user.userId())
                .targetGrades(request.targetGrades() != null ? request.targetGrades() : new ArrayList<>())
                .targetProjectIds(request.targetProjectIds() != null ? request.targetProjectIds() : new ArrayList<>())
                .taggedTeacherIds(new LinkedHashSet<>(taggedTeacherIds))
                .taggedAllTeachers(tagAllTeachers)
                .teacherOnly(teacherOnly)
                .build();

        Notice saved = noticeRepository.save(notice);

        List<String> taggedTeacherNames = tagAllTeachers
                ? List.of()
                : taggedTeachers.stream().map(UserEntity::getName).toList();
        // 공지 채널에는 학생도 있어 선생님 전용 공지는 보내지 않는다
        if (!teacherOnly) {
            noticeNotifier.sendDiscordAfterCommit(buildDiscordEmbed(saved, taggedTeacherNames), resolveMentionRoleIds(saved));
        }
        noticeNotifier.notifyTaggedTeachers(saved, taggedTeachers.stream().map(UserEntity::getId).toList(),
                user.userId(), user.name());

        return saved.getId();
    }

    @Transactional(readOnly = true)
    public List<ListNoticeResponse> getAllNotices(AuthenticatedUser viewer) {
        List<Notice> notices = isTeacher(viewer)
                ? noticeRepository.findAllByOrderByCreatedAtDesc()
                : noticeRepository.findAllByTeacherOnlyFalseOrderByCreatedAtDesc();
        Map<Long, String> teamNameMap = getTeamNameMap(notices);
        Map<Long, String> teacherNameMap = getTeacherNameMap(notices);

        return notices.stream()
                .map(notice -> ListNoticeResponse.from(notice, resolveTeamNames(notice, teamNameMap),
                        resolveTaggedTeachers(notice, teacherNameMap)))
                .toList();
    }

    @Transactional(readOnly = true)
    public DetailNoticeResponse getNotice(Long noticeId, AuthenticatedUser viewer) {
        // 학생에게는 선생님 전용 공지가 있다는 사실도 알리지 않도록 없는 공지와 같게 응답한다
        Notice notice = noticeRepository.findById(noticeId)
                .filter(n -> !n.isTeacherOnly() || isTeacher(viewer))
                .orElseThrow(NoticeException::notFound);

        Map<Long, String> teamNameMap = getTeamNameMap(List.of(notice));
        Map<Long, String> teacherNameMap = getTeacherNameMap(List.of(notice));

        return DetailNoticeResponse.from(notice, resolveTeamNames(notice, teamNameMap),
                resolveTaggedTeachers(notice, teacherNameMap));
    }

    @Transactional(readOnly = true)
    public List<GetNoticeTeacherResponse> getTaggableTeachers(Long requesterId) {
        return findTaggableTeachers(requesterId).stream()
                .map(GetNoticeTeacherResponse::from)
                .toList();
    }

    @Transactional
    public void deleteNotice(Long noticeId) {
        Notice notice = noticeRepository.findById(noticeId)
                .orElseThrow(NoticeException::notFound);
        noticeRepository.delete(notice);
    }

    private static boolean isTeacher(AuthenticatedUser viewer) {
        return viewer != null && viewer.role() == Role.ADMIN && viewer.adminRole() != AdminRole.VOID;
    }

    private static boolean isEmpty(List<?> values) {
        return values == null || values.isEmpty();
    }

    private List<UserEntity> findTaggableTeachers(Long requesterId) {
        return userRepository.findAllByAdminRoleIsNotNullAndAdminRoleNotOrderByNameAscIdAsc(AdminRole.VOID).stream()
                .filter(teacher -> !Objects.equals(teacher.getId(), requesterId))
                .toList();
    }

    private List<UserEntity> loadTaggedTeachers(Long authorId, List<Long> taggedTeacherIds) {
        if (new HashSet<>(taggedTeacherIds).size() != taggedTeacherIds.size()) {
            throw NoticeException.duplicateTaggedTeacher();
        }
        if (taggedTeacherIds.contains(authorId)) {
            throw NoticeException.cannotTagSelf();
        }
        if (taggedTeacherIds.isEmpty()) {
            return List.of();
        }

        Map<Long, UserEntity> userMap = userRepository.findAllById(taggedTeacherIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        if (userMap.size() < taggedTeacherIds.size()) {
            throw NoticeException.taggedTeacherNotFound();
        }
        if (userMap.values().stream().anyMatch(u -> !isTaggableTeacher(u))) {
            throw NoticeException.taggedUserNotTeacher();
        }
        return taggedTeacherIds.stream().map(userMap::get).toList();
    }

    private boolean isTaggableTeacher(UserEntity user) {
        return user.getAdminRole() != null && user.getAdminRole() != AdminRole.VOID;
    }

    private Map<Long, String> getTeamNameMap(List<Notice> notices) {
        Set<Long> projectIds = notices.stream()
                .flatMap(n -> n.getTargetProjectIds().stream())
                .collect(Collectors.toSet());

        if (projectIds.isEmpty()) {
            return Map.of();
        }

        return projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, Project::getTeamName));
    }

    private List<String> resolveTeamNames(Notice notice, Map<Long, String> teamNameMap) {
        return notice.getTargetProjectIds().stream()
                .map(teamNameMap::get)
                .filter(name -> name != null)
                .toList();
    }

    private Map<Long, String> getTeacherNameMap(List<Notice> notices) {
        Set<Long> teacherIds = notices.stream()
                .flatMap(n -> n.getTaggedTeacherIds().stream())
                .collect(Collectors.toSet());

        if (teacherIds.isEmpty()) {
            return Map.of();
        }

        return userRepository.findAllById(teacherIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getName));
    }

    private List<GetNoticeTeacherResponse> resolveTaggedTeachers(Notice notice, Map<Long, String> teacherNameMap) {
        return notice.getTaggedTeacherIds().stream()
                .filter(teacherNameMap::containsKey)
                .map(id -> new GetNoticeTeacherResponse(id, teacherNameMap.get(id)))
                .sorted(TEACHER_ORDER)
                .toList();
    }

    private List<String> resolveMentionRoleIds(Notice notice) {
        List<String> roleIds = new ArrayList<>();
        notice.getTargetGrades().stream()
                .distinct()
                .sorted()
                .map(discordMentionRoles::gradeRoleId)
                .flatMap(Optional::stream)
                .forEach(roleIds::add);
        if (notice.isTaggedAllTeachers() || !notice.getTaggedTeacherIds().isEmpty()) {
            discordMentionRoles.teacherRoleId().ifPresent(roleIds::add);
        }
        return roleIds;
    }

    private MessageEmbed buildDiscordEmbed(Notice notice, List<String> taggedTeacherNames) {
        Map<Long, String> teamNameMap = getTeamNameMap(List.of(notice));
        List<String> teamNames = resolveTeamNames(notice, teamNameMap);

        EmbedBuilder embedBuilder = new EmbedBuilder()
                .setColor(NOTICE_EMBED_COLOR)
                .setTitle("📢 " + notice.getTitle())
                .setDescription(notice.getContent())
                .setFooter("GIF 공지")
                .setTimestamp(notice.getCreatedAt().atZone(ZoneId.systemDefault()));

        if (!notice.getTargetGrades().isEmpty()) {
            String grades = notice.getTargetGrades().stream()
                    .map(grade -> grade + "학년")
                    .collect(Collectors.joining(" · "));
            embedBuilder.addField("대상 학년", grades, true);
        }
        if (!teamNames.isEmpty()) {
            embedBuilder.addField("대상 팀", String.join(" · ", teamNames), true);
        }
        if (notice.isTaggedAllTeachers()) {
            embedBuilder.addField("태그된 선생님", ALL_TEACHERS_LABEL, true);
        } else if (!taggedTeacherNames.isEmpty()) {
            String teachers = taggedTeacherNames.stream()
                    .map(name -> name + " 선생님")
                    .collect(Collectors.joining(" · "));
            embedBuilder.addField("태그된 선생님", truncateFieldValue(teachers), true);
        }

        return embedBuilder.build();
    }

    private String truncateFieldValue(String value) {
        if (value.length() <= MessageEmbed.VALUE_MAX_LENGTH) {
            return value;
        }
        return value.substring(0, MessageEmbed.VALUE_MAX_LENGTH - 1) + "…";
    }
}
