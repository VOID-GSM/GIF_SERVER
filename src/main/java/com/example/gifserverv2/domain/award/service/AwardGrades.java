package com.example.gifserverv2.domain.award.service;

import com.example.gifserverv2.domain.award.exception.AwardException;

final class AwardGrades {

    static final int[] ALL = {1, 2};

    private AwardGrades() {
    }

    static int validate(Integer grade) {
        if (grade == null || (grade != 1 && grade != 2)) {
            throw AwardException.invalidGrade();
        }
        return grade;
    }
}
