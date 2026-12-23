package com.example.gifserverv2.domain.form.service;

import com.example.gifserverv2.domain.form.dto.request.SubmitFormRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitAnswerRequest;
import com.example.gifserverv2.domain.form.dto.request.UpdateSubmitRequest;
import com.example.gifserverv2.domain.form.dto.response.DetailFormResponse;
import com.example.gifserverv2.domain.form.dto.response.ListFormResponse;
import com.example.gifserverv2.domain.form.dto.response.SubmitDetailFormResponse;
import com.example.gifserverv2.domain.form.entity.CalendarEvent;
import com.example.gifserverv2.domain.form.entity.Form;
import com.example.gifserverv2.domain.form.entity.FormField;
import com.example.gifserverv2.domain.form.entity.FormFieldAnswer;
import com.example.gifserverv2.domain.form.entity.FormSubmit;
import com.example.gifserverv2.domain.form.exception.FormException;
import com.example.gifserverv2.domain.form.repository.FormFieldAnswerRepository;
import com.example.gifserverv2.domain.form.repository.FormFieldRepository;
import com.example.gifserverv2.domain.form.repository.FormRepository;
import com.example.gifserverv2.domain.form.repository.FormSubmitRepository;
import com.example.gifserverv2.domain.project.entity.Project;
import com.example.gifserverv2.domain.project.exception.ProjectException;
import com.example.gifserverv2.domain.project.repository.ProjectMemberRepository;
import com.example.gifserverv2.domain.project.repository.ProjectRepository;
import com.example.gifserverv2.domain.push.entity.PushMessageTemplate;
import com.example.gifserverv2.domain.push.service.PushSenderService;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import com.example.gifserverv2.domain.user.repository.UserRepository;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ClientFormService {

    private final FormRepository formRepository;
    private final FormFieldRepository formFieldRepository;
    private final FormSubmitRepository formSubmitRepository;
    private final FormFieldAnswerRepository formFieldAnswerRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final QueryFormService queryFormService;
    private final ProjectRepository projectRepository;
    private final UserRepository userRepository;
    private final PushSenderService pushSenderService;
    private final FileStorageService fileStorageService;

    public List<ListFormResponse> getAnnouncedForms(AuthenticatedUser viewer, Long projectId) {
        if (projectId != null) {
            validateCanViewProject(viewer, projectId);
        }

        List<Form> forms = formRepository.findAllByAnnouncedTrueOrderByDeadlineAsc();

        if (projectId == null) {
            return forms.stream()
                    .map(form -> ListFormResponse.from(form, false, null))
                    .toList();
        }

        Map<Long, FormSubmit> submitMap = new HashMap<>();
        for (FormSubmit submit : formSubmitRepository.findAllByProjectId(projectId)) {
            submitMap.put(submit.getForm().getId(), submit);
        }

        return forms.stream()
                .map(form -> {
                    FormSubmit submit = submitMap.get(form.getId());
                    boolean submitted = submit != null;
                    Boolean deadlineComplied = submit != null ? submit.isDeadlineComplied() : null;
                    return ListFormResponse.from(form, submitted, deadlineComplied);
                })
                .toList();
    }

    public DetailFormResponse getForm(AuthenticatedUser viewer, Long formId, Long projectId) {
        if (projectId != null) {
            validateCanViewProject(viewer, projectId);
        }

        Form form = queryFormService.getFormOrThrow(formId);
        if (!form.isAnnounced()) throw FormException.notAnnounced();

        Boolean deadlineComplied = null;
        if (projectId != null) {
            deadlineComplied = formSubmitRepository
                    .findByFormIdAndProjectId(formId, projectId)
                    .map(FormSubmit::isDeadlineComplied)
                    .orElse(null);
        }

        return DetailFormResponse.from(form, deadlineComplied);
    }

    @Transactional
    public Long submitForm(Long userId, SubmitFormRequest request) {
        Form form = queryFormService.getFormOrThrow(request.formId());

        if (!form.isAnnounced()) throw FormException.notAnnounced();

        if (!projectMemberRepository.existsByProjectIdAndUserId(request.projectId(), userId)) {
            throw ProjectException.notMember();
        }

        if (formSubmitRepository.existsByFormIdAndProjectId(form.getId(), request.projectId())) {
            throw FormException.alreadySubmitted();
        }

        FormSubmit submit = FormSubmit.builder()
                .form(form)
                .projectId(request.projectId())
                .submittedByUserId(userId)
                .build();
        // 같은 팀의 동시 제출은 uk_form_submit_form_project 에서 막힌다
        try {
            formSubmitRepository.saveAndFlush(submit);
        } catch (DataIntegrityViolationException e) {
            throw FormException.alreadySubmitted();
        }

        List<Long> fieldIds = request.answers().stream()
                .map(SubmitFormRequest.AnswerRequest::fieldId)
                .toList();
        validateRequiredFieldsIncluded(form, fieldIds);
        Map<Long, FormField> fieldsById = formFieldRepository.findAllById(fieldIds).stream()
                .collect(Collectors.toMap(FormField::getId, f -> f));
        if (fieldsById.size() != new HashSet<>(fieldIds).size()) {
            throw FormException.fieldNotFound();
        }
        if (fieldsById.values().stream().anyMatch(field -> !field.getForm().getId().equals(form.getId()))) {
            throw FormException.fieldNotInForm();
        }

        List<FormFieldAnswer> newAnswers = new ArrayList<>();
        for (SubmitFormRequest.AnswerRequest answerReq : request.answers()) {
            FormField field = fieldsById.get(answerReq.fieldId());

            validateAnswerNotEmpty(field, answerReq.textAnswer(), answerReq.filePath(), answerReq.dateAnswer());
            validateFilePath(answerReq.filePath(), null);

            if (field.getType() == FormField.FieldType.TEXT
                    && answerReq.textAnswer() != null
                    && answerReq.textAnswer().length() > 10000) {
                throw new FormException(HttpStatus.BAD_REQUEST, "답변은 10000자를 초과할 수 없습니다.");
            }

            FormFieldAnswer answer = FormFieldAnswer.builder()
                    .formSubmit(submit)
                    .formField(field)
                    .textAnswer(answerReq.textAnswer())
                    .filePath(answerReq.filePath())
                    .fileSize(answerReq.fileSize())
                    .build();

            if (field.getType() == FormField.FieldType.CALENDAR && answerReq.dateAnswer() != null) {
                answerReq.dateAnswer().forEach(eventReq -> {
                    CalendarEvent event = CalendarEvent.builder()
                            .formFieldAnswer(answer)
                            .eventName(eventReq.eventName())
                            .startDate(java.time.LocalDate.parse(eventReq.startDate()))
                            .endDate(java.time.LocalDate.parse(eventReq.endDate()))
                            .color(eventReq.color())
                            .build();
                    answer.getCalendarEvents().add(event);
                });
            }

            newAnswers.add(answer);
        }
        formFieldAnswerRepository.saveAll(newAnswers);

        return submit.getId();
    }

    @Transactional
    public void updateSubmit(Long userId, UpdateSubmitRequest request) {
        FormSubmit submit = formSubmitRepository.findById(request.submitId())
                .orElseThrow(FormException::notSubmitted);

        if (!projectMemberRepository.existsByProjectIdAndUserId(submit.getProjectId(), userId)) {
            throw ProjectException.notMember();
        }

        if (request.answers() == null) {
            throw new FormException(HttpStatus.BAD_REQUEST, "답변 목록은 필수입니다.");
        }

        Map<Long, UpdateSubmitAnswerRequest> answerMap = new HashMap<>();
        for (UpdateSubmitAnswerRequest answer : request.answers()) {
            answerMap.put(answer.fieldId(), answer);
        }
        validateRequiredFieldsIncluded(submit.getForm(), answerMap.keySet());

        List<FormFieldAnswer> existing = formFieldAnswerRepository.findAllByFormSubmitId(request.submitId());
        Map<Long, String> existingFilePaths = new HashMap<>();
        for (FormFieldAnswer answer : existing) {
            if (answer.getFilePath() != null) {
                existingFilePaths.put(answer.getFormField().getId(), answer.getFilePath());
            }
        }
        formFieldAnswerRepository.deleteAll(existing);

        List<FormField> fields = formFieldRepository.findAllById(answerMap.keySet());
        if (fields.size() != answerMap.size()) {
            throw FormException.fieldNotFound();
        }

        List<FormFieldAnswer> newAnswers = new ArrayList<>();
        for (FormField field : fields) {
            if (!field.getForm().getId().equals(submit.getForm().getId())) {
                throw FormException.fieldNotInForm();
            }

            UpdateSubmitAnswerRequest answerReq = answerMap.get(field.getId());

            validateAnswerNotEmpty(field, answerReq.textAnswer(), answerReq.filePath(), answerReq.dateAnswer());
            validateFilePath(answerReq.filePath(), existingFilePaths.get(field.getId()));

            if (field.getType() == FormField.FieldType.TEXT
                    && answerReq.textAnswer() != null
                    && answerReq.textAnswer().length() > 10000) {
                throw FormException.textAnswerTooLong();
            }

            FormFieldAnswer answer = FormFieldAnswer.builder()
                    .formSubmit(submit)
                    .formField(field)
                    .textAnswer(answerReq.textAnswer())
                    .filePath(answerReq.filePath())
                    .fileSize(answerReq.fileSize())
                    .originalFileName(answerReq.originalFileName())
                    .build();

            if (field.getType() == FormField.FieldType.CALENDAR && answerReq.dateAnswer() != null) {
                answerReq.dateAnswer().forEach(eventReq -> {
                    CalendarEvent event = CalendarEvent.builder()
                            .formFieldAnswer(answer)
                            .eventName(eventReq.eventName())
                            .startDate(eventReq.startDate())
                            .endDate(eventReq.endDate())
                            .color(eventReq.color())
                            .build();
                    answer.getCalendarEvents().add(event);
                });
            }
            newAnswers.add(answer);
        }
        formFieldAnswerRepository.saveAll(newAnswers);

        submit.updateSubmitter(userId);
        submit.clearAiSummary();
    }

    public SubmitDetailFormResponse getMySubmit(AuthenticatedUser viewer, Long formId, Long projectId) {
        validateCanViewProject(viewer, projectId);

        FormSubmit submit = formSubmitRepository
                .findByFormIdAndProjectIdWithAnswers(formId, projectId)
                .orElseThrow(FormException::notSubmitted);

        String teamName = projectRepository.findById(projectId)
                .map(Project::getTeamName)
                .orElse(null);
        UserEntity user = userRepository.findById(submit.getSubmittedByUserId())
                .orElse(null);
        String submittedByName = user != null ? user.getName() : null;
        String submittedByStudentNumber = user != null ? user.getStudentNumber() : null;

        return SubmitDetailFormResponse.from(submit, teamName, submittedByName, submittedByStudentNumber);
    }

    // 선생님은 모든 팀의 제출 현황을 본다(관리자 화면이 GET /api/form?projectId= 로 조회).
    private void validateCanViewProject(AuthenticatedUser viewer, Long projectId) {
        if (viewer.role() == Role.ADMIN) {
            return;
        }
        if (!projectMemberRepository.existsByProjectIdAndUserId(projectId, viewer.userId())) {
            throw ProjectException.notMember();
        }
    }

    /**
     * 요청에 아예 빠진 필수 항목을 막는다. 포함된 답의 내용은 validateAnswerNotEmpty 가 검사한다.
     * FILE 은 제출 후 업로드 API 로 따로 올리므로 여기서 검사하지 않고, 제출 조회의 missingRequiredFieldIds 로 드러낸다.
     */
    private void validateRequiredFieldsIncluded(Form form, Collection<Long> answeredFieldIds) {
        for (FormField field : form.getFields()) {
            if (field.isRequired()
                    && field.getType() != FormField.FieldType.FILE
                    && !answeredFieldIds.contains(field.getId())) {
                throw FormException.requiredAnswerMissing(field.getTitle());
            }
        }
    }

    // 서버 저장소 경로는 업로드 API가 이 항목에 저장한 값만 유지할 수 있다. 외부 링크는 그대로 받는다
    private void validateFilePath(String filePath, String existingFilePath) {
        if (fileStorageService.isStoredFileUrl(filePath) && !filePath.equals(existingFilePath)) {
            throw FormException.invalidFilePath();
        }
    }

    private void validateAnswerNotEmpty(FormField field, String textAnswer, String filePath, List<?> dateAnswer) {
        if (!field.isRequired()) {
            return;
        }

        switch (field.getType()) {
            case TEXT -> {
                if (textAnswer == null || textAnswer.isBlank()) {
                    throw FormException.requiredAnswerMissing(field.getTitle());
                }
            }
            case FILE -> {
                if (filePath == null || filePath.isBlank()) {
                    throw FormException.requiredAnswerMissing(field.getTitle());
                }
            }
            case CALENDAR -> {
                if (dateAnswer == null || dateAnswer.isEmpty()) {
                    throw FormException.requiredAnswerMissing(field.getTitle());
                }
            }
        }
    }
}