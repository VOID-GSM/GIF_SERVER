package com.example.gifserverv2.domain.form.repository;

import com.example.gifserverv2.domain.form.entity.FormFieldAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FormFieldAnswerRepository extends JpaRepository<FormFieldAnswer, Long> {

    List<FormFieldAnswer> findAllByFormSubmitId(Long formSubmitId);

    Optional<FormFieldAnswer> findByFormSubmitIdAndFormFieldId(Long formSubmitId, Long formFieldId);

    @Query("select distinct a.formField.id from FormFieldAnswer a where a.formField.id in :fieldIds")
    List<Long> findAnsweredFieldIds(@Param("fieldIds") Collection<Long> fieldIds);

}