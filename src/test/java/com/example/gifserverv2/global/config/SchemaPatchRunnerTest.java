package com.example.gifserverv2.global.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 마이페이지 테이블이 ddl-auto 없이도 만들어지는지 MySQL 호환 모드 H2 로 확인한다.
 */
class SchemaPatchRunnerTest {

    private JdbcTemplate jdbc;
    private SchemaPatchRunner runner;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("CREATE TABLE users (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, email VARCHAR(255) NOT NULL)");
        runner = new SchemaPatchRunner(dataSource);
    }

    @Test
    void 마이페이지_테이블과_컬럼이_없으면_만든다() {
        runner.run(null);

        jdbc.update("INSERT INTO users (id, email, major, profile_image_url) VALUES (1, 'a@gsm.hs.kr', '백엔드', NULL)");
        jdbc.update("INSERT INTO user_tech_stack (user_id, sort_order, name) VALUES (1, 0, 'Spring')");
        jdbc.update("INSERT INTO user_link (user_id, title, url) VALUES (1, '블로그', 'https://blog.example.com')");

        assertThat(jdbc.queryForObject("SELECT name FROM user_tech_stack WHERE user_id = 1", String.class)).isEqualTo("Spring");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_link", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT major FROM users WHERE id = 1", String.class)).isEqualTo("백엔드");
    }

    @Test
    void 활동_기록_댓글_좋아요_신고_테이블을_만들고_중복_좋아요와_신고를_막는다() {
        runner.run(null);

        jdbc.update("INSERT INTO retrospective_comment (retrospective_id, user_id, author_name, content, created_at) "
                + "VALUES (1, 2, '홍길동', '댓글', CURRENT_TIMESTAMP)");
        assertThat(jdbc.queryForObject("SELECT hidden FROM retrospective_comment", Boolean.class)).isFalse();
        for (String insert : new String[]{
                "INSERT INTO retrospective_like (retrospective_id, user_id, created_at) VALUES (1, 2, CURRENT_TIMESTAMP)",
                "INSERT INTO retrospective_comment_like (comment_id, user_id, created_at) VALUES (1, 2, CURRENT_TIMESTAMP)",
                "INSERT INTO retrospective_comment_report (comment_id, reporter_id, reason, created_at) VALUES (1, 2, 'SPAM', CURRENT_TIMESTAMP)"}) {
            jdbc.update(insert);
            assertThatThrownBy(() -> jdbc.update(insert)).isInstanceOf(Exception.class);
        }
    }

    @Test
    void 학생_관리_테이블이_없으면_만든다() {
        runner.run(null);

        jdbc.update("INSERT INTO student_roster (student_number, name, grade, class_no, student_no) VALUES ('1101', '김학생', 1, 1, 1)");
        jdbc.update("INSERT INTO team_join_request (project_id, user_id, requested_by, status, created_at) "
                + "VALUES (1, 2, 3, 'PENDING', CURRENT_TIMESTAMP)");

        assertThat(jdbc.queryForObject("SELECT name FROM student_roster WHERE student_number = '1101'", String.class)).isEqualTo("김학생");
        assertThat(jdbc.queryForObject("SELECT status FROM team_join_request", String.class)).isEqualTo("PENDING");
    }

    @Test
    void 커밋_코인_지급_테이블을_만들고_기존_연동_계정의_연동_시각을_채운다() {
        jdbc.execute("ALTER TABLE users ADD COLUMN github_username VARCHAR(255) NULL");
        jdbc.execute("CREATE TABLE coin_account (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, "
                + "balance INT NOT NULL, last_synced_commit_count INT NOT NULL)");
        jdbc.update("INSERT INTO users (id, email, github_username) VALUES (1, 'a@gsm.hs.kr', 'octocat'), (2, 'b@gsm.hs.kr', NULL)");

        runner.run(null);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = 1 AND github_connected_at IS NOT NULL", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = 2 AND github_connected_at IS NULL", Integer.class)).isEqualTo(1);
        // 엔티티에서 빠진 커밋 수 컬럼 없이도 계정을 만들 수 있다
        jdbc.update("INSERT INTO coin_account (user_id, balance, last_commit_synced_at) VALUES (1, 0, NULL)");
        jdbc.update("INSERT INTO rewarded_commit (user_id, sha, fingerprint, created_at) VALUES (1, 'abc', 'fp', CURRENT_TIMESTAMP)");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO rewarded_commit (user_id, sha, fingerprint, created_at) "
                + "VALUES (1, 'abc', 'fp2', CURRENT_TIMESTAMP)")).isInstanceOf(Exception.class);
    }

    @Test
    void 담당_교사_배정에_요청자_컬럼이_없으면_추가하고_기존_행은_null이다() {
        jdbc.execute("CREATE TABLE project_teacher_assignment (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, status VARCHAR(20) NOT NULL)");
        jdbc.update("INSERT INTO project_teacher_assignment (id, status) VALUES (1, 'PENDING')");

        runner.run(null);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM project_teacher_assignment WHERE requested_by IS NULL", Integer.class)).isEqualTo(1);
        jdbc.update("INSERT INTO project_teacher_assignment (status, requested_by) VALUES ('PENDING', 3)");
    }

    @Test
    void 해제한_GitHub_아이디_컬럼이_없으면_추가한다() {
        runner.run(null);

        jdbc.update("INSERT INTO users (id, email, github_disconnected_username) VALUES (1, 'a@gsm.hs.kr', 'octocat')");
        assertThat(jdbc.queryForObject("SELECT github_disconnected_username FROM users WHERE id = 1", String.class)).isEqualTo("octocat");
    }

    @Test
    void 여러_번_실행해도_기존_데이터를_유지한다() {
        runner.run(null);
        jdbc.update("INSERT INTO users (id, email) VALUES (1, 'a@gsm.hs.kr')");
        jdbc.update("INSERT INTO user_link (user_id, url) VALUES (1, 'https://blog.example.com')");

        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_link", Integer.class)).isEqualTo(1);
    }

    @Test
    void 테이블이_이미_있어도_빠진_인덱스는_만든다() {
        // ddl-auto 로 테이블만 만들어졌거나, 이전 실행에서 인덱스 생성만 실패한 상황
        jdbc.execute("CREATE TABLE team_join_request (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, user_id BIGINT NOT NULL, status VARCHAR(20) NOT NULL)");
        jdbc.execute("CREATE INDEX idx_team_join_request_user_status ON team_join_request (user_id, status)");

        runner.run(null);

        assertThat(indexNames("TEAM_JOIN_REQUEST"))
                .contains("IDX_TEAM_JOIN_REQUEST_USER_STATUS", "IDX_TEAM_JOIN_REQUEST_PROJECT_STATUS");
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    @Test
    void 이미_있는_댓글_좋아요_테이블에_사용자별_조회_인덱스를_추가한다() {
        jdbc.execute("CREATE TABLE project_comment (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, user_id BIGINT NOT NULL, created_at DATETIME(6) NOT NULL)");
        jdbc.execute("CREATE TABLE project_like (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, user_id BIGINT NOT NULL, created_at DATETIME(6) NOT NULL)");

        runner.run(null);

        assertThat(indexNames("PROJECT_COMMENT")).contains("IDX_PROJECT_COMMENT_USER");
        assertThat(indexNames("PROJECT_LIKE")).contains("IDX_PROJECT_LIKE_USER");
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    @Test
    void 고양이_술래잡기_판단_컬럼을_VARCHAR로_바꾸고_확신도를_NULL_허용으로_바꾼다() {
        // Hibernate 6 가 MySQL 에 만든 enum NOT NULL 컬럼
        jdbc.execute("CREATE TABLE cat_chase_judgment (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "judgment ENUM('FOUND','MISSED') NOT NULL, "
                + "confidence ENUM('VERY_CONFIDENT','CONFIDENT','SOMEWHAT_UNSURE','UNSURE') NOT NULL)");

        runner.run(null);

        jdbc.update("INSERT INTO cat_chase_judgment (judgment, confidence) VALUES ('TIMEOUT', NULL)");
        assertThat(jdbc.queryForObject("SELECT judgment FROM cat_chase_judgment", String.class)).isEqualTo("TIMEOUT");
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    @Test
    void VARCHAR_NOT_NULL인_확신도_컬럼도_NULL_허용으로_바꾼다() {
        jdbc.execute("CREATE TABLE cat_chase_judgment (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "judgment VARCHAR(20) NOT NULL, confidence VARCHAR(20) NOT NULL)");

        runner.run(null);

        jdbc.update("INSERT INTO cat_chase_judgment (judgment, confidence) VALUES ('TIMEOUT', NULL)");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cat_chase_judgment WHERE confidence IS NULL", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void 아이템_보유_테이블에_사용자_아이템_UNIQUE_인덱스를_추가한다() {
        createUserItemTable();

        runner.run(null);

        assertThat(indexNames("USER_ITEM")).contains("UK_USER_ITEM_USER_ITEM");
        jdbc.update("INSERT INTO user_item (user_id, item_id, is_equipped) VALUES (1, 1, FALSE)");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO user_item (user_id, item_id, is_equipped) VALUES (1, 1, FALSE)"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void 아이템_보유_중복_행이_있으면_UNIQUE_인덱스를_만들지_못해도_실행은_계속된다() {
        createUserItemTable();
        jdbc.update("INSERT INTO user_item (user_id, item_id, is_equipped) VALUES (1, 1, FALSE)");
        jdbc.update("INSERT INTO user_item (user_id, item_id, is_equipped) VALUES (1, 1, FALSE)");

        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();

        assertThat(indexNames("USER_ITEM")).doesNotContain("UK_USER_ITEM_USER_ITEM");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_item", Integer.class)).isEqualTo(2);
    }

    private void createUserItemTable() {
        jdbc.execute("CREATE TABLE user_item (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "user_id BIGINT NOT NULL, item_id BIGINT NOT NULL, is_equipped BOOLEAN NOT NULL)");
    }

    @Test
    void 동시_요청_중복을_막는_UNIQUE_인덱스를_추가한다() {
        jdbc.execute("CREATE TABLE form_submit (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "form_id BIGINT NOT NULL, project_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE score (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, evaluator_id VARCHAR(255) NOT NULL)");
        jdbc.execute("CREATE TABLE project_member (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, user_id BIGINT NOT NULL)");

        runner.run(null);

        assertThat(indexNames("FORM_SUBMIT")).contains("UK_FORM_SUBMIT_FORM_PROJECT");
        assertThat(indexNames("SCORE")).contains("UK_SCORE_PROJECT_EVALUATOR");
        assertThat(indexNames("PROJECT_MEMBER")).contains("UK_PROJECT_MEMBER_PROJECT_USER");
        jdbc.update("INSERT INTO project_member (project_id, user_id) VALUES (1, 1)");
        jdbc.update("INSERT INTO project_member (project_id, user_id) VALUES (2, 1)");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO project_member (project_id, user_id) VALUES (1, 1)"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    }

    @Test
    void 기존_중복_행이_있는_테이블은_UNIQUE_인덱스를_건너뛰고_나머지는_만든다() {
        jdbc.execute("CREATE TABLE form_submit (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "form_id BIGINT NOT NULL, project_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE score (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "project_id BIGINT NOT NULL, evaluator_id VARCHAR(255) NOT NULL)");
        jdbc.update("INSERT INTO form_submit (form_id, project_id) VALUES (1, 1)");
        jdbc.update("INSERT INTO form_submit (form_id, project_id) VALUES (1, 1)");

        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();

        assertThat(indexNames("FORM_SUBMIT")).doesNotContain("UK_FORM_SUBMIT_FORM_PROJECT");
        assertThat(indexNames("SCORE")).contains("UK_SCORE_PROJECT_EVALUATOR");
    }

    @Test
    void 도입_뒤_Entity로만_생긴_테이블을_모두_만든다() {
        jdbc.execute("CREATE TABLE project (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)");

        runner.run(null);

        for (String table : java.util.List.of("cat_chase_round", "cat_chase_question", "cat_chase_question_cat_position",
                "cat_chase_question_mouse_position", "cat_chase_judgment", "coin_account", "item", "user_item",
                "project_comment", "project_like", "project_view", "project_view_count", "score_area", "score_item",
                "score_item_option", "project_item_score", "retrospective_post", "retrospective_bookmark",
                "retrospective_related_work", "retrospective_tag", "retrospective_report", "road_making_round", "road_making_problem", "inquiry")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE UPPER(TABLE_NAME) = ?",
                    Integer.class, table.toUpperCase())).as(table).isEqualTo(1);
        }
        assertThat(indexNames("CAT_CHASE_ROUND")).contains("IDX_CAT_CHASE_ROUND_RANKING");
        assertThat(indexNames("ROAD_MAKING_ROUND")).contains("IDX_ROAD_MAKING_ROUND_RANKING");
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    @Test
    void 도입_뒤_Entity로만_추가된_컬럼을_기존_테이블에_넣는다() {
        jdbc.execute("CREATE TABLE project (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE project_member (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, project_id BIGINT NOT NULL, user_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE notifications (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)");
        jdbc.update("INSERT INTO users (id, email) VALUES (1, 'a@gsm.hs.kr')");

        runner.run(null);

        jdbc.update("UPDATE users SET github_username = 'octocat', github_avatar_url = 'a', github_access_token = 't' WHERE id = 1");
        jdbc.update("INSERT INTO project (id, class_no, team_no) VALUES (1, 2, 3)");
        jdbc.update("INSERT INTO project_member (project_id, user_id, part) VALUES (1, 1, '백엔드')");
        jdbc.update("INSERT INTO notifications (target_url) VALUES ('/project/1')");
        assertThat(jdbc.queryForObject("SELECT coin_balance FROM users WHERE id = 1", Integer.class)).isZero();
    }

    @Test
    void 이전_모양으로_있던_테이블에_나중에_추가된_컬럼을_넣는다() {
        jdbc.execute("CREATE TABLE project (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE cat_chase_round (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, "
                + "created_at DATETIME(6) NOT NULL)");
        jdbc.execute("CREATE TABLE cat_chase_judgment (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, round_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE road_making_round (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE road_making_problem (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, round_id BIGINT NOT NULL)");
        jdbc.execute("CREATE TABLE retrospective_related_work (retrospective_id BIGINT NOT NULL, work_title VARCHAR(200))");
        jdbc.execute("CREATE TABLE score_area (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) NOT NULL)");
        jdbc.execute("CREATE TABLE score_item (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, area_id BIGINT NOT NULL, "
                + "name VARCHAR(100) NOT NULL)");
        jdbc.update("INSERT INTO cat_chase_round (user_id, created_at) VALUES (1, CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO score_area (name) VALUES ('기획')");

        runner.run(null);

        jdbc.update("INSERT INTO project (advisor_teacher_id) VALUES (7)");
        jdbc.update("INSERT INTO cat_chase_judgment (round_id, question_id) VALUES (1, 1)");
        jdbc.update("INSERT INTO road_making_round (user_id) VALUES (1)");
        jdbc.update("INSERT INTO road_making_problem (round_id, submitted_fences) VALUES (1, '[]')");
        jdbc.update("INSERT INTO retrospective_related_work (retrospective_id, work_url) VALUES (1, 'https://a.com')");
        jdbc.update("INSERT INTO score_item (area_id, name) VALUES (1, '완성도')");
        assertThat(jdbc.queryForObject("SELECT question_count + answered_count + correct_count FROM cat_chase_round",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT completed FROM road_making_round", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("SELECT answered FROM road_making_problem", Boolean.class)).isFalse();
        assertThat(jdbc.queryForObject("SELECT delete_token FROM score_area", Long.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT delete_token FROM score_item", Long.class)).isZero();
        assertThat(indexNames("CAT_CHASE_ROUND")).contains("IDX_CAT_CHASE_ROUND_RANKING");
        assertThat(indexNames("ROAD_MAKING_ROUND")).contains("IDX_ROAD_MAKING_ROUND_RANKING");
    }

    @Test
    void 문의와_팀_참가_요청의_enum_상태_컬럼을_VARCHAR로_바꾼다() {
        jdbc.execute("CREATE TABLE inquiry (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, status ENUM('PENDING','ANSWERED') NOT NULL)");
        jdbc.execute("CREATE TABLE team_join_request (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, project_id BIGINT NOT NULL, "
                + "user_id BIGINT NOT NULL, requested_by BIGINT NOT NULL, status ENUM('PENDING','ACCEPTED') NOT NULL, "
                + "reject_reason VARCHAR(200) NULL, created_at DATETIME(6) NOT NULL, responded_at DATETIME(6) NULL)");

        runner.run(null);

        jdbc.update("INSERT INTO inquiry (status) VALUES ('NEW_STATUS')");
        jdbc.update("INSERT INTO team_join_request (project_id, user_id, requested_by, status, created_at) "
                + "VALUES (1, 2, 3, 'CANCELLED', CURRENT_TIMESTAMP)");
        assertThat(jdbc.queryForObject("SELECT status FROM inquiry", String.class)).isEqualTo("NEW_STATUS");
    }

    @Test
    void 입력_틀이_남은_일본어_번역만_지우고_나머지는_둔다() {
        jdbc.execute("CREATE TABLE project (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "description_ja VARCHAR(2000) NULL, description_ja_source_hash VARCHAR(64) NULL, ai_summary_ja VARCHAR(1000) NULL)");
        jdbc.update("INSERT INTO project (id, description_ja, description_ja_source_hash, ai_summary_ja) VALUES (?, ?, ?, ?)",
                1L, "<keep>\nGIF\n</keep>\n\n<text>\nGIFです。\n</text>", "h1", "<text>\n要約です。\n</text>");
        jdbc.update("INSERT INTO project (id, description_ja, description_ja_source_hash, ai_summary_ja) VALUES (?, ?, ?, ?)",
                2L, "GIFです。<keep>は</keep>", "h2", "要約です。");
        jdbc.update("INSERT INTO project (id, description_ja, description_ja_source_hash, ai_summary_ja) VALUES (?, ?, ?, ?)",
                3L, "本文です。\n</text>", "h3", "<keep>\nGIF\n</keep>\n要約です。");

        runner.run(null);

        assertThat(jdbc.queryForList("SELECT id FROM project WHERE description_ja IS NULL AND description_ja_source_hash IS NULL ORDER BY id", Long.class))
                .containsExactly(1L, 3L);
        assertThat(jdbc.queryForList("SELECT id FROM project WHERE ai_summary_ja IS NULL ORDER BY id", Long.class))
                .containsExactly(1L, 3L);
        assertThat(jdbc.queryForObject("SELECT description_ja FROM project WHERE id = 2", String.class)).isEqualTo("GIFです。<keep>は</keep>");
        assertThat(jdbc.queryForObject("SELECT ai_summary_ja FROM project WHERE id = 2", String.class)).isEqualTo("要約です。");
    }

    @Test
    void external_profile은_한_번만_등록돼_있다() throws Exception {
        java.lang.reflect.Field field = SchemaPatchRunner.class.getDeclaredField("REQUIRED_TABLES");
        field.setAccessible(true);
        Object[] specs = (Object[]) field.get(null);
        java.util.Map<String, Long> counts = java.util.Arrays.stream(specs)
                .map(spec -> spec.toString().split("[=,]")[1])
                .collect(java.util.stream.Collectors.groupingBy(name -> name, java.util.stream.Collectors.counting()));
        assertThat(counts).allSatisfy((name, count) -> assertThat(count).as(name).isEqualTo(1L));
    }

    @Test
    void 리프레시_토큰_테이블과_사용자_인덱스를_만들고_해시는_UNIQUE다() {
        runner.run(null);

        assertThat(indexNames("REFRESH_TOKEN")).contains("IDX_REFRESH_TOKEN_USER_ID");
        jdbc.update("INSERT INTO refresh_token (user_id, token_hash, expires_at, created_at, revoked_at, revoke_reason, replaced_by_id) "
                + "VALUES (1, 'hash-a', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, NULL, NULL, NULL)");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO refresh_token (user_id, token_hash, expires_at, created_at) "
                + "VALUES (2, 'hash-a', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    @Test
    void ddl_auto가_enum으로_만든_폐기_사유_컬럼을_VARCHAR로_바꾼다() {
        jdbc.execute("CREATE TABLE refresh_token (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "user_id BIGINT NOT NULL, token_hash VARCHAR(64) NOT NULL, expires_at DATETIME(6) NOT NULL, "
                + "created_at DATETIME(6) NOT NULL, revoked_at DATETIME(6) NULL, "
                + "revoke_reason ENUM('ROTATED','LOGOUT') NULL, replaced_by_id BIGINT NULL)");

        runner.run(null);

        jdbc.update("INSERT INTO refresh_token (user_id, token_hash, expires_at, created_at, revoked_at, revoke_reason) "
                + "VALUES (1, 'hash-a', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 'REUSE_DETECTED')");
        assertThat(jdbc.queryForObject("SELECT revoke_reason FROM refresh_token", String.class)).isEqualTo("REUSE_DETECTED");
        assertThat(indexNames("REFRESH_TOKEN")).contains("IDX_REFRESH_TOKEN_USER_ID");
    }

    @Test
    void 길_만들기_라운드에_사용자_상태_인덱스를_만든다() {
        jdbc.execute("CREATE TABLE road_making_round (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, "
                + "status VARCHAR(20) NOT NULL)");

        runner.run(null);

        assertThat(indexNames("ROAD_MAKING_ROUND")).contains("IDX_ROAD_MAKING_ROUND_USER_STATUS");
        assertThatCode(() -> runner.run(null)).doesNotThrowAnyException();
    }

    private java.util.List<String> indexNames(String table) {
        return jdbc.queryForList(
                "SELECT UPPER(INDEX_NAME) FROM INFORMATION_SCHEMA.INDEXES WHERE UPPER(TABLE_NAME) = ?", String.class, table);
    }

    @Test
    void 활동_기록_요약_컬럼을_늘리고_짧게_잘린_기존_요약만_수정_시각을_두고_다시_만든다() {
        jdbc.execute("CREATE TABLE retrospective_post (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY, "
                + "user_id BIGINT NOT NULL, summary VARCHAR(200), content TEXT, updated_at DATETIME(6) NOT NULL)");
        String longBody = "가".repeat(350);
        String shortBody = "짧은 본문";
        String endsWithEllipsis = "원래 말줄임표로 끝나는 글…";
        jdbc.update("INSERT INTO retrospective_post (id, user_id, summary, content, updated_at) VALUES "
                + "(1, 1, ?, ?, '2026-12-01 10:00:00'), (2, 1, ?, ?, '2026-12-01 10:00:00'), "
                + "(3, 1, ?, ?, '2026-12-01 10:00:00'), (4, 1, NULL, NULL, '2026-12-01 10:00:00')",
                "가".repeat(150) + "…", longBody, shortBody, shortBody, endsWithEllipsis, endsWithEllipsis);

        runner.run(null);
        runner.run(null);

        assertThat(jdbc.queryForObject("SELECT summary FROM retrospective_post WHERE id = 1", String.class))
                .isEqualTo("가".repeat(300) + "…");
        assertThat(jdbc.queryForObject("SELECT summary FROM retrospective_post WHERE id = 2", String.class)).isEqualTo(shortBody);
        assertThat(jdbc.queryForObject("SELECT summary FROM retrospective_post WHERE id = 3", String.class)).isEqualTo(endsWithEllipsis);
        assertThat(jdbc.queryForObject("SELECT summary FROM retrospective_post WHERE id = 4", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM retrospective_post WHERE updated_at = '2026-12-01 10:00:00'", Integer.class))
                .isEqualTo(4);
        jdbc.update("UPDATE retrospective_post SET summary = ? WHERE id = 2", "나".repeat(400));
    }

    @Test
    void 새로_만드는_활동_기록_테이블의_요약_컬럼은_300자와_말줄임표를_담는다() {
        runner.run(null);

        assertThatCode(() -> jdbc.update("INSERT INTO retrospective_post (is_draft, bookmark_count, created_at, updated_at, user_id, summary) "
                + "VALUES (0, 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1, ?)", "가".repeat(300) + "…")).doesNotThrowAnyException();
    }
}
