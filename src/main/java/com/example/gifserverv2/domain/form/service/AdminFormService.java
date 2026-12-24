package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.CreateFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateFormRequest;
import com.example.gifserverv2.domain.form.dto.response.DetailFormResponse;
import com.example.gifserverv2.domain.form.dto.response.ListFormResponse;
import com.example.gifserverv2.domain.form.dto.response.SubmitDetailFormResponse;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.entity.FormFieldAnswer;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
import com.example.gifserverv2.domain.form.exception.FormException;
import com.example.gifserverv2.domain.form.repository.FormFieldAnswerRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.event.PushAfterCommitEvent;
import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.file.AllowedFileExtensions;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AdminFormService {

    private final FormRepository formRepository;
    private final FormSubmitRepository formSubmitRepository;
    private final FormFieldAnswerRepository formFieldAnswerRepository;
    private final QueryFormService queryFormService;
    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final FileStorageService fileStorageService;

    @Transactional
    public Long createForm(Long userId, CreateFormRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

        validateFormAdmin(user, "양식 생성 권한이 없습니다.");
        validateDeadlineNotPast(request.deadline());

        Form form = Form.builder()
                .title(request.title())
                .deadline(request.deadline())
                .createdByUserId(userId)
                .fields(new ArrayList<>())
                .build();

        if (request.fields() != null) {
            List<FormField> formFields = request.fields().stream()
                    .map(fieldReq -> FormField.builder()
                            .form(form)
                            .title(fieldReq.title())
                            .description(fieldReq.description())
                            .type(fieldReq.type())
                            .orderIndex(fieldReq.orderIndex())
                            .allowedExtensions(normalizeExtensions(fieldReq.type(), fieldReq.allowedExtensions()))
                            .required(fieldReq.required())
                            .build())
                    .toList();
            form.getFields().addAll(formFields);
        }

        return formRepository.save(form).getId();
    }

    @Transactional
    public void updateForm(Long userId, Long formId, UpdateFormRequest request) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

        validateFormAdmin(user, "양식 수정 권한이 없습니다.");
        validateDeadlineNotPast(request.deadline());

        Form form = queryFormService.getFormOrThrow(formId);

        List<FormField> reconciledFields = new ArrayList<>();
        if (request.fields() != null) {
            Map<Long, FormField> existingFieldsById = form.getFields().stream()
                    .filter(field -> field.getId() != null)
                    .collect(Collectors.toMap(FormField::getId, field -> field));

            for (UpdateFormRequest.FieldRequest fieldReq : request.fields()) {
                String allowedExtensions = normalizeExtensions(fieldReq.type(), fieldReq.allowedExtensions());
                FormField existingField = fieldReq.id() != null ? existingFieldsById.get(fieldReq.id()) : null;

                if (existingField != null) {
                    if (existingField.isRequired() && !fieldReq.required()) {
                        throw FormException.cannotChangeRequiredToOptional(existingField.getTitle());
                    }
                    existingField.update(fieldReq.title(), fieldReq.description(), fieldReq.type(),
                            fieldReq.orderIndex(), allowedExtensions, fieldReq.required());
                    reconciledFields.add(existingField);
                } else {
                    reconciledFields.add(FormField.builder()
                            .form(form)
                            .title(fieldReq.title())
                            .description(fieldReq.description())
                            .type(fieldReq.type())
                            .orderIndex(fieldReq.orderIndex())
                            .allowedExtensions(allowedExtensions)
                            .required(fieldReq.required())
                            .build());
                }
            }
        }

        validateRemovedFieldsHaveNoAnswers(form.getFields(), reconciledFields);
        form.update(request.title(), request.description(), request.deadline(), request.targetGrade(), reconciledFields);
    }

    private void validateRemovedFieldsHaveNoAnswers(List<FormField> currentFields, List<FormField> keptFields) {
        List<FormField> removedFields = currentFields.stream()
                .filter(field -> !keptFields.contains(field))
                .toList();
        if (removedFields.isEmpty()) {
            return;
        }

        Set<Long> answeredFieldIds = new HashSet<>(formFieldAnswerRepository.findAnsweredFieldIds(
                removedFields.stream().map(FormField::getId).toList()));
        removedFields.stream()
                .filter(field -> answeredFieldIds.contains(field.getId()))
                .findFirst()
                .ifPresent(field -> {
                    throw FormException.cannotDeleteAnsweredField(field.getTitle());
                });
    }

    private String normalizeExtensions(FormField.FieldType type, List<String> extensions) {
        if (type != FormField.FieldType.FILE || extensions == null || extensions.isEmpty()) {
            return null;
        }

        List<String> normalized = extensions.stream()
                .filter(ext -> ext != null && !ext.isBlank())
                .map(ext -> {
                    String trimmed = ext.trim().toLowerCase();
                    return trimmed.startsWith(".") ? trimmed.substring(1) : trimmed;
                })
                .distinct()
                .toList();

        List<String> unsupported = normalized.stream()
                .filter(ext -> !AllowedFileExtensions.isSupported(ext))
                .toList();
        if (!unsupported.isEmpty()) {
            throw FormException.invalidAllowedExtension(unsupported);
        }

        return String.join(",", normalized);
    }

    @Transactional
    public void announceForm(Long formId) {
        Form form = queryFormService.getFormOrThrow(formId);
        form.announce();

        String body = PushMessageTemplate.FORM_ANNOUNCED.formatBody(form.getTitle());
        String targetUrl = PushMessageTemplate.FORM_ANNOUNCED.formatTargetUrl(form.getId());
        String tag = PushMessageTemplate.FORM_ANNOUNCED.formatTag(form.getId());

        List<Long> targetUserIds = (form.getTargetGrade() == null)
                ? userRepository.findAllStudentIds()
                : userRepository.findStudentIdsByGrade(String.valueOf(form.getTargetGrade()));

        eventPublisher.publishEvent(new PushAfterCommitEvent(targetUserIds, PushMessageTemplate.FORM_ANNOUNCED, body, targetUrl, tag));
    }

    @Transactional
    public void deleteForm(Long userId, Long formId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "사용자를 찾을 수 없습니다."));

        validateFormAdmin(user, "양식 삭제 권한이 없습니다.");

        Form form = queryFormService.getFormOrThrow(formId);

        List<FormSubmit> submits = formSubmitRepository.findAllByFormIdWithAnswers(formId);
        for (FormSubmit submit : submits) {
            for (FormFieldAnswer answer : submit.getAnswers()) {
                if (answer.getFilePath() != null) {
                    fileStorageService.delete(answer.getFilePath());
                }
            }
        }
        formSubmitRepository.deleteAll(submits);

        formRepository.delete(form);
    }

    @Transactional(readOnly = true)
    public List<ListFormResponse> getAllFormsForAdmin(Integer grade) {
        List<Form> forms = (grade == null)
                ? formRepository.findAll()
                : formRepository.findAllByTargetGrade(grade);

        return forms.stream()
                .map(ListFormResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SubmitDetailFormResponse> getSubmitListByForm(Long formId) {
        Form form = queryFormService.getFormOrThrow(formId);
        List<FormSubmit> submits = formSubmitRepository.findAllByFormIdWithAnswers(form.getId());

        Set<Long> projectIds = submits.stream()
                .map(FormSubmit::getProjectId)
                .collect(Collectors.toSet());
        Set<Long> userIds = submits.stream()
                .map(FormSubmit::getSubmittedByUserId)
                .collect(Collectors.toSet());

        Map<Long, String> teamNameMap = projectRepository.findAllById(projectIds).stream()
                .collect(Collectors.toMap(Project::getId, Project::getTeamName));

        Map<Long, UserEntity> userMap = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(UserEntity::getId, user -> user));

        return submits.stream()
                .map(submit -> {
                    String teamName = teamNameMap.get(submit.getProjectId());
                    UserEntity user = userMap.get(submit.getSubmittedByUserId());
                    String submittedByName = user != null ? user.getName() : null;
                    String submittedByStudentNumber = user != null ? user.getStudentNumber() : null;
                    return SubmitDetailFormResponse.from(submit, teamName, submittedByName, submittedByStudentNumber);
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ListFormResponse> getDraftForms() {
        return formRepository.findAllByAnnouncedFalseOrderByCreatedAtDesc().stream()
                .map(ListFormResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DetailFormResponse getDraftForm(Long formId) {
        Form form = formRepository.findByIdAndAnnouncedFalse(formId)
                .orElseThrow(FormException::notFound);
        return DetailFormResponse.from(form, null);
    }

    private void validateDeadlineNotPast(LocalDateTime deadline) {
        if (deadline != null && deadline.isBefore(LocalDateTime.now())) {
            throw FormException.deadlineInPast();
        }
    }

    private void validateFormAdmin(UserEntity user, String errorMessage) {
        AdminRole adminRole = user.getAdminRole();
        if (adminRole != AdminRole.MASTER && adminRole != AdminRole.VOID) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, errorMessage);
        }
    }

    @Transactional
    public void updateSubmitDeadlineCompliance(AuthenticatedUser user, Long submitId, Boolean deadlineComplied) {
        FormSubmit submit = formSubmitRepository.findById(submitId)
                .orElseThrow(FormException::notSubmitted);

        // 학생회는 자기 팀 제출을 바꿀 수 없다. 선생님(ADMIN)은 팀에 속하지 않으므로 검사하지 않는다
        if (user.role() == Role.USER
                && projectMemberRepository.existsByProjectIdAndUserId(submit.getProjectId(), user.userId())) {
            throw FormException.ownTeamSubmitForbidden();
        }

        submit.overrideDeadlineComplied(deadlineComplied);
    }
}