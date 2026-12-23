package com.example.gifserverv2.domain.user.repository;

import com.example.gifserverv2.domain.user.entity.AdminRole;
import com.example.gifserverv2.domain.user.entity.Role;
import com.example.gifserverv2.domain.user.entity.UserEntity;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = {
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect"
})
class StudentIdQueryTest {

    @Autowired UserRepository userRepository;

    @Test
    void 양식_공지_대상_학생_ID에는_선생님과_외부_사용자가_없다() {
        Long first = userRepository.save(new UserEntity("s1101@gsm.hs.kr", "1학년", "1101", Role.USER, "1")).getId();
        Long second = userRepository.save(new UserEntity("s2101@gsm.hs.kr", "2학년", "2101", Role.USER, "2")).getId();
        UserEntity teacher = new UserEntity("t@gsm.hs.kr", "선생님", null, Role.ADMIN);
        teacher.updateAdminAdditionalInfo(AdminRole.GENERAL_TEACHER, "선생님", null, false);
        Long teacherId = userRepository.save(teacher).getId();
        Long externalId = userRepository.save(new UserEntity("visitor@gmail.com", "방문객", null, Role.EXTERNAL)).getId();

        assertThat(userRepository.findAllStudentIds()).contains(first, second).doesNotContain(teacherId, externalId);
        assertThat(userRepository.findStudentIdsByGrade("2")).contains(second).doesNotContain(first, teacherId, externalId);
    }
}
