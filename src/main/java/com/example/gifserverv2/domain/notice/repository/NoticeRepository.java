package com.example.gifserverv2.domain.notice.repository;

import com.example.gifserverv2.domain.notice.entity.Notice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NoticeRepository extends JpaRepository<Notice, Long> {
    List<Notice> findAllByOrderByCreatedAtDesc();

    List<Notice> findAllByTeacherOnlyFalseOrderByCreatedAtDesc();
}