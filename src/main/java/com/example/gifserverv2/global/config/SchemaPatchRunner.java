package com.example.gifserverv2.global.config;

import com.example.gifserverv2.domain.retrospective.service.RetrospectiveService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaPatchRunner implements ApplicationRunner {

    private final DataSource dataSource;

    /**
     * ddl-auto 로 만들어지지 않는 환경을 위해 없으면 생성한다. 컬럼 점검보다 먼저 실행된다.
     * 인덱스는 테이블과 따로 확인한다. 테이블이 이미 있어도(ddl-auto 로 만들어졌거나, 이전 실행에서 인덱스 생성만 실패한 경우)
     * 빠진 인덱스는 만든다.
     */
    private static final TableSpec[] REQUIRED_TABLES = {
            new TableSpec("user_tech_stack",
                    "CREATE TABLE IF NOT EXISTS user_tech_stack (" +
                            "user_id BIGINT NOT NULL, " +
                            "sort_order INT NOT NULL, " +
                            "name VARCHAR(30) NOT NULL, " +
                            "PRIMARY KEY (user_id, sort_order), " +
                            "CONSTRAINT fk_user_tech_stack_user FOREIGN KEY (user_id) REFERENCES users (id))"),
            new TableSpec("user_link",
                    "CREATE TABLE IF NOT EXISTS user_link (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "user_id BIGINT NOT NULL, " +
                            "title VARCHAR(30) NULL, " +
                            "url VARCHAR(500) NOT NULL, " +
                            "PRIMARY KEY (id))",
                    new IndexSpec("idx_user_link_user_id", "user_id")),
            new TableSpec("student_roster",
                    "CREATE TABLE IF NOT EXISTS student_roster (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "student_number VARCHAR(10) NOT NULL, " +
                            "name VARCHAR(50) NOT NULL, " +
                            "grade INT NOT NULL, " +
                            "class_no INT NOT NULL, " +
                            "student_no INT NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_student_roster_student_number UNIQUE (student_number))"),
            new TableSpec("team_join_request",
                    "CREATE TABLE IF NOT EXISTS team_join_request (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "project_id BIGINT NOT NULL, " +
                            "user_id BIGINT NOT NULL, " +
                            "requested_by BIGINT NOT NULL, " +
                            "status VARCHAR(20) NOT NULL, " +
                            "reject_reason VARCHAR(200) NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "responded_at DATETIME(6) NULL, " +
                            "PRIMARY KEY (id))",
                    new IndexSpec("idx_team_join_request_user_status", "user_id, status"),
                    new IndexSpec("idx_team_join_request_project_status", "project_id, status")),
            new TableSpec("rewarded_commit",
                    "CREATE TABLE IF NOT EXISTS rewarded_commit (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "user_id BIGINT NOT NULL, " +
                            "sha VARCHAR(40) NOT NULL, " +
                            "fingerprint VARCHAR(64) NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_rewarded_commit_user_sha UNIQUE (user_id, sha))",
                    new IndexSpec("idx_rewarded_commit_user_fingerprint", "user_id, fingerprint")),
            // 프로젝트명·팀명·팀원 이름 일본어 표기 캐시 (#281)
            new TableSpec("name_translation",
                    "CREATE TABLE IF NOT EXISTS name_translation (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "kind VARCHAR(20) NOT NULL, " +
                            "source VARCHAR(255) NOT NULL, " +
                            "source_hash VARCHAR(64) NOT NULL, " +
                            "translated_ja VARCHAR(255) NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_name_translation_source_hash UNIQUE (source_hash))"),
            // 공지 선생님 태그 (#293)
            new TableSpec("notice_tagged_teacher",
                    "CREATE TABLE IF NOT EXISTS notice_tagged_teacher (" +
                            "notice_id BIGINT NOT NULL, " +
                            "teacher_id BIGINT NOT NULL, " +
                            "PRIMARY KEY (notice_id, teacher_id), " +
                            "CONSTRAINT fk_notice_tagged_teacher_notice FOREIGN KEY (notice_id) REFERENCES notice (id))"),
            // 공지 첨부 이미지 (#503)
            new TableSpec("notice_image",
                    "CREATE TABLE IF NOT EXISTS notice_image (" +
                            "notice_id BIGINT NOT NULL, " +
                            "image_url VARCHAR(500) NOT NULL, " +
                            "sort_order INT NOT NULL, " +
                            "PRIMARY KEY (notice_id, sort_order), " +
                            "CONSTRAINT fk_notice_image_notice FOREIGN KEY (notice_id) REFERENCES notice (id))"),
            // 외부 사용자 이름·전화번호. 2027-01-08 파기 (#351)
            new TableSpec("external_profile",
                    "CREATE TABLE IF NOT EXISTS external_profile (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "user_id BIGINT NOT NULL, " +
                            "name VARCHAR(50) NULL, " +
                            "phone_encrypted VARCHAR(255) NULL, " +
                            "phone_hash VARCHAR(64) NULL, " +
                            "over14_confirmed TINYINT(1) NOT NULL DEFAULT 0, " +
                            "terms_agreed_at DATETIME(6) NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "purged_at DATETIME(6) NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_external_profile_user UNIQUE (user_id), " +
                            "CONSTRAINT uk_external_profile_phone_hash UNIQUE (phone_hash), " +
                            "CONSTRAINT fk_external_profile_user FOREIGN KEY (user_id) REFERENCES users (id))"),
            // 선생님 순위 투표 (#350)
            new TableSpec("teacher_rank_vote",
                    "CREATE TABLE IF NOT EXISTS teacher_rank_vote (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "evaluator_id BIGINT NOT NULL, " +
                            "grade INT NOT NULL, " +
                            "vote_rank INT NOT NULL, " +
                            "project_id BIGINT NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "updated_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_teacher_rank_vote_evaluator_grade_rank UNIQUE (evaluator_id, grade, vote_rank), " +
                            "CONSTRAINT uk_teacher_rank_vote_evaluator_grade_project UNIQUE (evaluator_id, grade, project_id))",
                    new IndexSpec("idx_teacher_rank_vote_grade", "grade")),
            // 인기상·워스트상 투표 (#352)
            new TableSpec("award_vote",
                    "CREATE TABLE IF NOT EXISTS award_vote (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "user_id BIGINT NOT NULL, " +
                            "account_type VARCHAR(20) NOT NULL, " +
                            "award_type VARCHAR(20) NOT NULL, " +
                            "grade INT NOT NULL, " +
                            "project_id BIGINT NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "updated_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_award_vote_user_type_grade UNIQUE (user_id, award_type, grade))",
                    new IndexSpec("idx_award_vote_type_grade", "award_type, grade")),
            new TableSpec("award_setting",
                    "CREATE TABLE IF NOT EXISTS award_setting (" +
                            "id BIGINT NOT NULL, " +
                            "student_enabled TINYINT(1) NOT NULL DEFAULT 0, " +
                            "teacher_enabled TINYINT(1) NOT NULL DEFAULT 0, " +
                            "external_enabled TINYINT(1) NOT NULL DEFAULT 0, " +
                            "worst_enabled TINYINT(1) NOT NULL DEFAULT 0, " +
                            "start_at DATETIME(6) NULL, " +
                            "end_at DATETIME(6) NULL, " +
                            "popular_published TINYINT(1) NOT NULL DEFAULT 0, " +
                            "popular_published_at DATETIME(6) NULL, " +
                            "worst_published TINYINT(1) NOT NULL DEFAULT 0, " +
                            "show_vote_count TINYINT(1) NOT NULL DEFAULT 0, " +
                            "popular_finalized_at DATETIME(6) NULL, " +
                            "worst_finalized_at DATETIME(6) NULL, " +
                            "updated_at DATETIME(6) NULL, " +
                            "updated_by BIGINT NULL, " +
                            "PRIMARY KEY (id))"),
            // 공개한 순간의 인기상·워스트상 수상팀 (#449)
            new TableSpec("award_winner_snapshot",
                    "CREATE TABLE IF NOT EXISTS award_winner_snapshot (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "award_type VARCHAR(20) NOT NULL, " +
                            "grade INT NOT NULL, " +
                            "project_id BIGINT NOT NULL, " +
                            "name VARCHAR(20) NOT NULL, " +
                            "team_name VARCHAR(20) NOT NULL, " +
                            "logo VARCHAR(255) NULL, " +
                            "vote_count INT NOT NULL, " +
                            "vote_rate DOUBLE NOT NULL, " +
                            "tied TINYINT(1) NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id))",
                    new IndexSpec("idx_award_winner_snapshot_type", "award_type")),
            // 동점일 때 MASTER 가 정한 인기상·워스트상 수상팀 (#464)
            new TableSpec("award_tie_decision",
                    "CREATE TABLE IF NOT EXISTS award_tie_decision (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "award_type VARCHAR(20) NOT NULL, " +
                            "grade INT NOT NULL, " +
                            "project_id BIGINT NOT NULL, " +
                            "decided_by BIGINT NOT NULL, " +
                            "decided_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_award_tie_decision_type_grade UNIQUE (award_type, grade))"),
            // #372: SchemaPatchRunner 도입(2026-08-26) 뒤 Entity 로만 생긴 테이블. Hibernate(MySQLDialect)가 만드는 DDL 과 같고, enum 은 VARCHAR 로 둔다
            new TableSpec("cat_chase_judgment",
                    "CREATE TABLE IF NOT EXISTS cat_chase_judgment (" +
                            "had_mouse bit not null, " +
                            "position integer not null, " +
                            "created_at datetime(6) not null, " +
                            "id bigint not null auto_increment, " +
                            "question_id bigint, " +
                            "round_id bigint not null, " +
                            "confidence varchar(20), " +
                            "judgment varchar(20) not null, " +
                            "primary key (id))"),
            new TableSpec("cat_chase_question",
                    "CREATE TABLE IF NOT EXISTS cat_chase_question (" +
                            "answered bit not null, " +
                            "correct bit not null, " +
                            "sequence integer not null, " +
                            "answered_at datetime(6), " +
                            "cats_revealed_at datetime(6), " +
                            "created_at datetime(6) not null, " +
                            "id bigint not null auto_increment, " +
                            "round_id bigint not null, " +
                            "primary key (id))"),
            new TableSpec("cat_chase_question_cat_position",
                    "CREATE TABLE IF NOT EXISTS cat_chase_question_cat_position (" +
                            "idx integer not null, " +
                            "position integer not null, " +
                            "question_id bigint not null, " +
                            "primary key (idx, question_id), " +
                            "constraint FKovlumk54oldl0s1xr5a141uv8 foreign key (question_id) references cat_chase_question (id))"),
            new TableSpec("cat_chase_question_mouse_position",
                    "CREATE TABLE IF NOT EXISTS cat_chase_question_mouse_position (" +
                            "idx integer not null, " +
                            "position integer not null, " +
                            "question_id bigint not null, " +
                            "primary key (idx, question_id), " +
                            "constraint FK4g5ky8sadvjybel33n1c3b2pr foreign key (question_id) references cat_chase_question (id))"),
            new TableSpec("cat_chase_round",
                    "CREATE TABLE IF NOT EXISTS cat_chase_round (" +
                            "answered_count int default 0 not null, " +
                            "coin_rewarded boolean default false not null, " +
                            "completed boolean default false not null, " +
                            "correct_count int default 0 not null, " +
                            "question_count int default 0 not null, " +
                            "created_at datetime(6) not null, " +
                            "finished_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "user_id bigint not null, " +
                            "primary key (id))"),
            new TableSpec("coin_account",
                    "CREATE TABLE IF NOT EXISTS coin_account (" +
                            "balance integer not null, " +
                            "id bigint not null auto_increment, " +
                            "last_commit_synced_at datetime(6), " +
                            "user_id bigint not null, " +
                            "primary key (id), " +
                            "constraint UKfuk1lmecugsrl8mgon3ga2fmu unique (user_id))"),
            new TableSpec("item",
                    "CREATE TABLE IF NOT EXISTS item (" +
                            "is_default bit not null, " +
                            "price integer not null, " +
                            "id bigint not null auto_increment, " +
                            "image_url varchar(255), " +
                            "item_key varchar(255) not null, " +
                            "name varchar(255) not null, " +
                            "category varchar(20) not null, " +
                            "primary key (id), " +
                            "constraint UKs5n165pbuviwifg8owig8v41u unique (item_key))"),
            new TableSpec("project_comment",
                    "CREATE TABLE IF NOT EXISTS project_comment (" +
                            "hidden bit not null, " +
                            "created_at datetime(6) not null, " +
                            "deleted_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "project_id bigint not null, " +
                            "user_id bigint not null, " +
                            "author_name varchar(50) not null, " +
                            "content varchar(500) not null, " +
                            "primary key (id))",
                    new IndexSpec("idx_project_comment_project", "project_id, created_at"),
                    new IndexSpec("idx_project_comment_user", "user_id, created_at")),
            new TableSpec("score_area",
                    "CREATE TABLE IF NOT EXISTS score_area (" +
                            "display_order integer not null, " +
                            "delete_token bigint default 0 not null, " +
                            "deleted_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "name varchar(100) not null, " +
                            "primary key (id), " +
                            "constraint uk_score_area_name unique (name, delete_token))"),
            new TableSpec("score_item",
                    "CREATE TABLE IF NOT EXISTS score_item (" +
                            "display_order integer not null, " +
                            "max_score integer not null, " +
                            "area_id bigint not null, " +
                            "delete_token bigint default 0 not null, " +
                            "deleted_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "name varchar(100) not null, " +
                            "criteria varchar(1000), " +
                            "primary key (id), " +
                            "constraint uk_score_item_area_name unique (area_id, name, delete_token), " +
                            "constraint FKnui5yb7jqt6oc60u2grnfqymr foreign key (area_id) references score_area (id))"),
            new TableSpec("project_item_score",
                    "CREATE TABLE IF NOT EXISTS project_item_score (" +
                            "score integer not null, " +
                            "created_at datetime(6) not null, " +
                            "evaluator_id bigint not null, " +
                            "id bigint not null auto_increment, " +
                            "project_id bigint not null, " +
                            "score_item_id bigint not null, " +
                            "updated_at datetime(6) not null, " +
                            "primary key (id), " +
                            "constraint uk_project_item_score unique (project_id, evaluator_id, score_item_id), " +
                            "constraint FK2ot82e5hhgxk3ngqv31m4exe4 foreign key (score_item_id) references score_item (id), " +
                            "constraint FKqok23rrx3npup09pxm6ep3ans foreign key (project_id) references project (id))"),
            new TableSpec("project_like",
                    "CREATE TABLE IF NOT EXISTS project_like (" +
                            "created_at datetime(6) not null, " +
                            "id bigint not null auto_increment, " +
                            "project_id bigint not null, " +
                            "user_id bigint not null, " +
                            "primary key (id), " +
                            "constraint uk_project_like_project_user unique (project_id, user_id))",
                    new IndexSpec("idx_project_like_user", "user_id, created_at")),
            new TableSpec("project_view",
                    "CREATE TABLE IF NOT EXISTS project_view (" +
                            "id bigint not null auto_increment, " +
                            "last_viewed_at datetime(6) not null, " +
                            "project_id bigint not null, " +
                            "user_id bigint not null, " +
                            "primary key (id), " +
                            "constraint uk_project_view_project_user unique (project_id, user_id))"),
            new TableSpec("project_view_count",
                    "CREATE TABLE IF NOT EXISTS project_view_count (" +
                            "project_id bigint not null, " +
                            "views bigint not null, " +
                            "primary key (project_id))"),
            new TableSpec("retrospective_bookmark",
                    "CREATE TABLE IF NOT EXISTS retrospective_bookmark (" +
                            "created_at datetime(6) not null, " +
                            "id bigint not null auto_increment, " +
                            "retrospective_id bigint not null, " +
                            "user_id bigint not null, " +
                            "primary key (id), " +
                            "constraint UK7775aelhevdei704rncmnkarm unique (retrospective_id, user_id))"),
            new TableSpec("retrospective_post",
                    "CREATE TABLE IF NOT EXISTS retrospective_post (" +
                            "is_draft bit not null, " +
                            "bookmark_count bigint not null, " +
                            "created_at datetime(6) not null, " +
                            "id bigint not null auto_increment, " +
                            "updated_at datetime(6) not null, " +
                            "user_id bigint not null, " +
                            "title varchar(100), " +
                            "summary varchar(400), " +
                            "category varchar(30), " +
                            "content text, " +
                            "visibility varchar(20), " +
                            "primary key (id))"),
            new TableSpec("retrospective_related_work",
                    "CREATE TABLE IF NOT EXISTS retrospective_related_work (" +
                            "work_number integer, " +
                            "retrospective_id bigint not null, " +
                            "work_title varchar(200), " +
                            "work_url varchar(500), " +
                            "work_type varchar(20), " +
                            "constraint FKbpmj8ug184hxn06b0by4yqlsk foreign key (retrospective_id) references retrospective_post (id))"),
            new TableSpec("retrospective_tag",
                    "CREATE TABLE IF NOT EXISTS retrospective_tag (" +
                            "retrospective_id bigint not null, " +
                            "tag varchar(30), " +
                            "constraint FK9kq7uxcgm61rcg6m82b05835w foreign key (retrospective_id) references retrospective_post (id))"),
            // 활동 기록 댓글·좋아요·댓글 신고 (#506)
            new TableSpec("retrospective_like",
                    "CREATE TABLE IF NOT EXISTS retrospective_like (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "retrospective_id BIGINT NOT NULL, " +
                            "user_id BIGINT NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_retrospective_like_retrospective_user UNIQUE (retrospective_id, user_id))"),
            new TableSpec("retrospective_comment",
                    "CREATE TABLE IF NOT EXISTS retrospective_comment (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "retrospective_id BIGINT NOT NULL, " +
                            "user_id BIGINT NOT NULL, " +
                            "author_name VARCHAR(50) NOT NULL, " +
                            "content VARCHAR(500) NOT NULL, " +
                            "hidden TINYINT(1) NOT NULL DEFAULT 0, " +
                            "deleted_at DATETIME(6) NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id))",
                    new IndexSpec("idx_retrospective_comment_retrospective", "retrospective_id"),
                    new IndexSpec("idx_retrospective_comment_user", "user_id, created_at")),
            new TableSpec("retrospective_comment_like",
                    "CREATE TABLE IF NOT EXISTS retrospective_comment_like (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "comment_id BIGINT NOT NULL, " +
                            "user_id BIGINT NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_retrospective_comment_like_comment_user UNIQUE (comment_id, user_id))"),
            new TableSpec("retrospective_comment_report",
                    "CREATE TABLE IF NOT EXISTS retrospective_comment_report (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "comment_id BIGINT NOT NULL, " +
                            "reporter_id BIGINT NOT NULL, " +
                            "reason VARCHAR(20) NOT NULL, " +
                            "detail VARCHAR(200) NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_retrospective_comment_report_comment_reporter UNIQUE (comment_id, reporter_id))"),
            new TableSpec("retrospective_report",
                    "CREATE TABLE IF NOT EXISTS retrospective_report (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "retrospective_id BIGINT NOT NULL, " +
                            "reporter_id BIGINT NOT NULL, " +
                            "reason VARCHAR(20) NOT NULL, " +
                            "detail VARCHAR(200) NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_retrospective_report_retrospective_reporter UNIQUE (retrospective_id, reporter_id))"),
            new TableSpec("road_making_round",
                    "CREATE TABLE IF NOT EXISTS road_making_round (" +
                            "coin_rewarded boolean default false not null, " +
                            "completed boolean default false not null, " +
                            "question_count int default 0 not null, " +
                            "solved_count integer not null, " +
                            "wrong_count integer not null, " +
                            "expires_at datetime(6) not null, " +
                            "finished_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "started_at datetime(6) not null, " +
                            "user_id bigint not null, " +
                            "status varchar(20) not null, " +
                            "primary key (id))"),
            new TableSpec("road_making_problem",
                    "CREATE TABLE IF NOT EXISTS road_making_problem (" +
                            "answered boolean default false not null, " +
                            "attempt_count integer not null, " +
                            "min_fence_count integer not null, " +
                            "sequence integer not null, " +
                            "solved bit not null, " +
                            "id bigint not null auto_increment, " +
                            "issued_at datetime(6) not null, " +
                            "round_id bigint not null, " +
                            "solved_at datetime(6), " +
                            "board_json TEXT not null, " +
                            "submitted_fences TEXT, " +
                            "primary key (id), " +
                            "constraint FKakdtxlhvmil5uni8pmla6fyvb foreign key (round_id) references road_making_round (id))"),
            new TableSpec("score_item_option",
                    "CREATE TABLE IF NOT EXISTS score_item_option (" +
                            "score integer not null, " +
                            "sort_order integer not null, " +
                            "score_item_id bigint not null, " +
                            "primary key (sort_order, score_item_id), " +
                            "constraint FK8wvtiu0ia6vw1sitod6x3089r foreign key (score_item_id) references score_item (id))"),
            new TableSpec("user_item",
                    "CREATE TABLE IF NOT EXISTS user_item (" +
                            "is_equipped bit not null, " +
                            "created_at datetime(6), " +
                            "id bigint not null auto_increment, " +
                            "item_id bigint not null, " +
                            "user_id bigint not null, " +
                            "primary key (id), " +
                            "constraint uk_user_item_user_item unique (user_id, item_id), " +
                            "constraint FKpnf7ma2ql912dg92xna4y89ix foreign key (item_id) references item (id), " +
                            "constraint FKdcjo77iqbb0cwvcgvu5vh1qxi foreign key (user_id) references users (id))"),
            new TableSpec("inquiry",
                    "CREATE TABLE IF NOT EXISTS inquiry (" +
                            "answered_at datetime(6), " +
                            "created_at datetime(6) not null, " +
                            "created_by_user_id bigint not null, " +
                            "file_size bigint, " +
                            "id bigint not null auto_increment, " +
                            "title varchar(100) not null, " +
                            "original_file_name varchar(500), " +
                            "file_path varchar(1000), " +
                            "answer_content varchar(2000), " +
                            "content varchar(2000) not null, " +
                            "status varchar(20) not null, " +
                            "primary key (id))"),
            // 리프레시 토큰 (#389)
            new TableSpec("refresh_token",
                    "CREATE TABLE IF NOT EXISTS refresh_token (" +
                            "id BIGINT NOT NULL AUTO_INCREMENT, " +
                            "user_id BIGINT NOT NULL, " +
                            "token_hash VARCHAR(64) NOT NULL, " +
                            "expires_at DATETIME(6) NOT NULL, " +
                            "created_at DATETIME(6) NOT NULL, " +
                            "revoked_at DATETIME(6) NULL, " +
                            "revoke_reason VARCHAR(20) NULL, " +
                            "replaced_by_id BIGINT NULL, " +
                            "PRIMARY KEY (id), " +
                            "CONSTRAINT uk_refresh_token_token_hash UNIQUE (token_hash))",
                    new IndexSpec("idx_refresh_token_user_id", "user_id")),
    };

    /**
     * 이미 있는 테이블에 나중에 추가한 인덱스. ddl-auto=update 는 기존 테이블에 인덱스를 추가하지 않는다.
     * 컬럼 추가보다 뒤에 실행된다.
     * 테이블이 없으면 건너뛴다. (그때는 엔티티로 테이블을 만들 때 인덱스도 함께 생긴다)
     */
    private static final TableIndexSpec[] REQUIRED_INDEXES = {
            // 동시 요청 중복 행 방지 (#366). 기존 중복 행이 있으면 만들지 못하고 에러 로그만 남긴다
            new TableIndexSpec("form_submit", IndexSpec.unique("uk_form_submit_form_project", "form_id, project_id")),
            new TableIndexSpec("score", IndexSpec.unique("uk_score_project_evaluator", "project_id, evaluator_id")),
            new TableIndexSpec("project_member", IndexSpec.unique("uk_project_member_project_user", "project_id, user_id")),
            // 마이페이지 내가 쓴 댓글·좋아요한 프로젝트 목록 (#248)
            new TableIndexSpec("project_comment", new IndexSpec("idx_project_comment_user", "user_id, created_at")),
            new TableIndexSpec("project_like", new IndexSpec("idx_project_like_user", "user_id, created_at")),
            // 같은 아이템 중복 보유 방지 (#363). 기존 중복 행이 있으면 만들지 못하고 에러 로그만 남긴다
            new TableIndexSpec("user_item", IndexSpec.unique("uk_user_item_user_item", "user_id, item_id")),
            // 역량검사 랭킹 (#372). 기존 테이블은 REQUIRED_COLUMNS 로 컬럼이 생긴 뒤에 만든다
            new TableIndexSpec("cat_chase_round", new IndexSpec("idx_cat_chase_round_ranking", "completed, question_count")),
            new TableIndexSpec("road_making_round", new IndexSpec("idx_road_making_round_ranking", "completed, question_count")),
            // 진행 중 라운드 잠금 조회가 다른 사용자 행까지 잠그지 않게 한다 (#397)
            new TableIndexSpec("road_making_round", new IndexSpec("idx_road_making_round_user_status", "user_id, status")),
    };

    /**
     * 없으면 추가한다. backfillSql 은 컬럼이 이미 있어도 매번 실행해서, 이전 실행에서 백필만 실패했어도 다시 시도한다.
     * 그래서 backfillSql 은 여러 번 실행해도 결과가 같아야 한다. (예: WHERE 새컬럼 IS NULL)
     */
    private static final ColumnSpec[] REQUIRED_COLUMNS = {
            new ColumnSpec("form", "created_by_user_id", "BIGINT NULL"),
            new ColumnSpec("form_field", "required", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("form_field", "allowed_extensions", "VARCHAR(200) NULL"),
            new ColumnSpec("user_item", "created_at", "DATETIME(6) NULL"),
            new ColumnSpec("form_submit", "deadline_complied_override", "TINYINT(1) NULL"),
            // #497 전에는 제출을 수정하면 submitted_at 을 덮어써서, 기존 행의 submitted_at 이 마지막 수정 시각이다
            new ColumnSpec("form_submit", "last_modified_at", "DATETIME(6) NULL",
                    "UPDATE form_submit SET last_modified_at = submitted_at WHERE last_modified_at IS NULL"),
            new ColumnSpec("form_field_answer", "project_id", "BIGINT NULL",
                    "UPDATE form_field_answer ffa " +
                            "JOIN form_submit fs ON ffa.form_submit_id = fs.id " +
                            "SET ffa.project_id = fs.project_id " +
                            "WHERE ffa.project_id IS NULL"),
            new ColumnSpec("calendar_event", "project_id", "BIGINT NULL",
                    "UPDATE calendar_event ce " +
                            "JOIN form_field_answer ffa ON ce.form_field_answer_id = ffa.id " +
                            "SET ce.project_id = ffa.project_id " +
                            "WHERE ce.project_id IS NULL"),
            new ColumnSpec("project_comment", "hidden", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("notice", "tagged_all_teachers", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("notice", "teacher_only", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("project_comment", "deleted_at", "DATETIME(6) NULL"),
            // 인기순 정렬용 좋아요 수 (#528). 매번 좋아요 테이블 기준으로 다시 맞춘다
            new ColumnSpec("retrospective_post", "like_count", "BIGINT NOT NULL DEFAULT 0",
                    "UPDATE retrospective_post SET like_count = " +
                            "(SELECT COUNT(*) FROM retrospective_like l WHERE l.retrospective_id = retrospective_post.id)"),
            new ColumnSpec("users", "major", "VARCHAR(50) NULL"),
            new ColumnSpec("users", "profile_image_url", "VARCHAR(500) NULL"),
            new ColumnSpec("retrospective_post", "thumbnail_url", "VARCHAR(500) NULL"),
            new ColumnSpec("retrospective_post", "hidden", "TINYINT(1) NOT NULL DEFAULT 0"),
            // #372: 도입 뒤 기존 테이블에 Entity 로만 추가된 컬럼
            new ColumnSpec("users", "github_username", "VARCHAR(255) NULL"),
            new ColumnSpec("users", "github_avatar_url", "VARCHAR(255) NULL"),
            new ColumnSpec("users", "github_access_token", "VARCHAR(255) NULL"),
            new ColumnSpec("users", "coin_balance", "INT NOT NULL DEFAULT 0"),
            new ColumnSpec("project", "class_no", "INT NULL"),
            new ColumnSpec("project", "team_no", "INT NULL"),
            new ColumnSpec("project_member", "part", "VARCHAR(30) NULL"),
            new ColumnSpec("notifications", "target_url", "VARCHAR(255) NULL"),
            new ColumnSpec("project", "advisor_teacher_id", "BIGINT NULL"),
            new ColumnSpec("cat_chase_round", "question_count", "INT NOT NULL DEFAULT 0"),
            new ColumnSpec("cat_chase_round", "answered_count", "INT NOT NULL DEFAULT 0"),
            new ColumnSpec("cat_chase_round", "correct_count", "INT NOT NULL DEFAULT 0"),
            new ColumnSpec("cat_chase_round", "completed", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("cat_chase_round", "coin_rewarded", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("cat_chase_round", "finished_at", "DATETIME(6) NULL"),
            new ColumnSpec("cat_chase_judgment", "question_id", "BIGINT NULL"),
            new ColumnSpec("cat_chase_question", "cats_revealed_at", "DATETIME(6) NULL"),
            new ColumnSpec("road_making_round", "question_count", "INT NOT NULL DEFAULT 0"),
            new ColumnSpec("road_making_round", "completed", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("road_making_round", "coin_rewarded", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("road_making_problem", "answered", "TINYINT(1) NOT NULL DEFAULT 0"),
            new ColumnSpec("road_making_problem", "submitted_fences", "TEXT NULL"),
            new ColumnSpec("retrospective_related_work", "work_url", "VARCHAR(500) NULL"),
            new ColumnSpec("score_area", "deleted_at", "DATETIME(6) NULL"),
            new ColumnSpec("score_area", "delete_token", "BIGINT NOT NULL DEFAULT 0"),
            new ColumnSpec("score_item", "deleted_at", "DATETIME(6) NULL"),
            new ColumnSpec("score_item", "delete_token", "BIGINT NOT NULL DEFAULT 0"),
            // 커밋 코인을 푸시 이벤트 기준으로 바꾸기 전(#250)에 연동한 계정은 배포 시각부터 집계한다
            new ColumnSpec("users", "github_connected_at", "DATETIME(6) NULL",
                    "UPDATE users SET github_connected_at = CURRENT_TIMESTAMP(6) " +
                            "WHERE github_username IS NOT NULL AND github_connected_at IS NULL"),
            // 같은 GitHub 계정으로 재연동하면 집계 시작 시각을 이어서 쓴다 (#295)
            new ColumnSpec("users", "github_disconnected_username", "VARCHAR(255) NULL"),
            new ColumnSpec("coin_account", "last_commit_synced_at", "DATETIME(6) NULL"),
            // 프로젝트 소개·AI 요약 일본어 번역 (#257)
            // 입력용 <keep>·<text> 틀이 남은 번역은 지워 다음 조회 때 다시 번역한다 (#422)
            new ColumnSpec("project", "description_ja", "VARCHAR(2000) NULL"),
            new ColumnSpec("project", "description_ja_source_hash", "VARCHAR(64) NULL",
                    "UPDATE project SET description_ja = NULL, description_ja_source_hash = NULL " +
                            "WHERE description_ja LIKE '<keep>%' OR description_ja LIKE '<text>%' OR description_ja LIKE '%</text>'"),
            new ColumnSpec("project", "ai_summary_ja", "VARCHAR(1000) NULL",
                    "UPDATE project SET ai_summary_ja = NULL " +
                            "WHERE ai_summary_ja LIKE '<keep>%' OR ai_summary_ja LIKE '<text>%' OR ai_summary_ja LIKE '%</text>'"),
            // 프로젝트명 머리말이 붙은 옛 규칙의 AI 요약을 지워 다음 조회 때 새 규칙으로 다시 만든다 (#416)
            // 숫자는 Project.AI_SUMMARY_VERSION 과 같아야 한다
            new ColumnSpec("project", "ai_summary_version", "INT NOT NULL DEFAULT 0",
                    "UPDATE project SET ai_summary = NULL, ai_summarized_at = NULL, ai_summary_ja = NULL " +
                            "WHERE ai_summary_version < 1 AND ai_summary IS NOT NULL"),
            // 담당 교사 배정 요청자. 응답 알림을 받을 선생님 (#289)
            new ColumnSpec("project_teacher_assignment", "requested_by", "BIGINT NULL"),
            // 학생회 여부. DataGSM 학생 로그인 때마다 갱신한다
            new ColumnSpec("users", "student_council", "TINYINT(1) NOT NULL DEFAULT 0"),
            // 공통 인증번호로 로그인한 적이 있는 계정. MASTER·VOID 자가 선택을 막는다 (#407)
            new ColumnSpec("users", "teacher_code_linked", "TINYINT(1) NOT NULL DEFAULT 0"),
            // 재학생 약관 동의 시각. null 이면 첫 로그인 때 약관 화면을 보여준다
            new ColumnSpec("users", "terms_agreed_at", "DATETIME(6) NULL"),
            new ColumnSpec("award_setting", "popular_published_at", "DATETIME(6) NULL"),
            // 수상팀 확정 시각 (#472). 확정 여부는 이 값으로만 판단하므로, 확정 시각 없이 수상팀을 저장한 #472 배포 전 행은
            // 그 상의 수상팀을 처음 저장한 시각으로 채운다 (#485)
            new ColumnSpec("award_setting", "popular_finalized_at", "DATETIME(6) NULL",
                    "UPDATE award_setting SET popular_finalized_at = " +
                            "(SELECT MIN(s.created_at) FROM award_winner_snapshot s WHERE s.award_type = 'POPULAR') " +
                            "WHERE popular_finalized_at IS NULL AND popular_published = 1 " +
                            "AND EXISTS (SELECT 1 FROM award_winner_snapshot s WHERE s.award_type = 'POPULAR')"),
            new ColumnSpec("award_setting", "worst_finalized_at", "DATETIME(6) NULL",
                    "UPDATE award_setting SET worst_finalized_at = " +
                            "(SELECT MIN(s.created_at) FROM award_winner_snapshot s WHERE s.award_type = 'WORST') " +
                            "WHERE worst_finalized_at IS NULL AND worst_published = 1 " +
                            "AND EXISTS (SELECT 1 FROM award_winner_snapshot s WHERE s.award_type = 'WORST')"),
    };

    /**
     * Hibernate 6 는 MySQL 에서 EnumType.STRING 컬럼을 enum('A','B') 타입으로 만든다.
     * 이후 Java enum 에 값이 추가되면(예: Role.EXTERNAL) ddl-auto=update 가 컬럼을 바꾸지 않아 저장 시
     * "Data truncated for column" 오류가 난다. enum 타입으로 남아 있는 컬럼을 VARCHAR 로 바꾼다.
     */
    private static final ColumnTypeSpec[] ENUM_COLUMNS_TO_VARCHAR = {
            new ColumnTypeSpec("users", "role", "VARCHAR(20) NOT NULL"),
            new ColumnTypeSpec("users", "admin_role", "VARCHAR(20) NULL"),
            new ColumnTypeSpec("users", "client_role", "VARCHAR(20) NULL"),
            new ColumnTypeSpec("cat_chase_judgment", "judgment", "VARCHAR(20) NOT NULL"),
            new ColumnTypeSpec("cat_chase_judgment", "confidence", "VARCHAR(20) NULL"),
            // ScoreCategory.VOTE 추가 (#350)
            new ColumnTypeSpec("evaluation_period", "category", "VARCHAR(20) NOT NULL"),
            // Hibernate 가 enum 으로 만든 상태 컬럼 (#372)
            new ColumnTypeSpec("inquiry", "status", "VARCHAR(20) NOT NULL"),
            new ColumnTypeSpec("team_join_request", "status", "VARCHAR(20) NOT NULL"),
            // ddl-auto=update 가 먼저 만들면 enum 타입이 된다 (#389)
            new ColumnTypeSpec("refresh_token", "revoke_reason", "VARCHAR(20) NULL"),
    };

    /**
     * ddl-auto=update 는 NOT NULL 컬럼을 NULL 허용으로 바꾸지 않는다. NOT NULL 로 남아 있는 컬럼을 NULL 허용으로 바꾼다.
     * enum 변환보다 뒤에 실행된다.
     */
    private static final ColumnTypeSpec[] COLUMNS_TO_NULLABLE = {
            // 고양이 술래잡기 TIMEOUT 판단은 확신도가 없다
            new ColumnTypeSpec("cat_chase_judgment", "confidence", "VARCHAR(20) NULL"),
            // 커밋 수 기반 동기화(#250 이전)에서 쓰던 컬럼. 엔티티에서 빠져서 NOT NULL 이면 계정 생성이 실패한다
            new ColumnTypeSpec("coin_account", "last_synced_commit_count", "INT NULL"),
    };

    /**
     * ddl-auto=update 는 VARCHAR 길이를 늘리지 않는다. 지정한 길이보다 짧은 컬럼을 늘린다. NULL 허용 변환보다 뒤에 실행된다.
     */
    private static final ColumnWidenSpec[] COLUMNS_TO_WIDEN = {
            // 목록 요약을 300자 + "…"로 늘림 (#534)
            new ColumnWidenSpec("retrospective_post", "summary", 400, "VARCHAR(400) NULL"),
    };

    @Override
    public void run(ApplicationArguments args) {
        try (Connection connection = dataSource.getConnection()) {
            for (TableSpec spec : REQUIRED_TABLES) {
                ensureTable(connection, spec);
            }
            for (ColumnSpec spec : REQUIRED_COLUMNS) {
                ensureColumn(connection, spec);
            }
            for (TableIndexSpec spec : REQUIRED_INDEXES) {
                ensureIndexIfTableExists(connection, spec);
            }
            for (ColumnTypeSpec spec : ENUM_COLUMNS_TO_VARCHAR) {
                convertEnumColumn(connection, spec);
            }
            for (ColumnTypeSpec spec : COLUMNS_TO_NULLABLE) {
                makeColumnNullable(connection, spec);
            }
            for (ColumnWidenSpec spec : COLUMNS_TO_WIDEN) {
                widenColumn(connection, spec);
            }
            regenerateShortRetrospectiveSummaries(connection);
        } catch (Exception e) {
            log.error("[SchemaPatch] Failed to connect to DB during schema check.", e);
        }
    }

    private void ensureTable(Connection connection, TableSpec spec) {
        try {
            if (!tableExists(connection, spec.table())) {
                execute(connection, spec.createSql());
                log.warn("[SchemaPatch] Created missing table {}.", spec.table());
            }
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/creating table {}.", spec.table(), e);
            return;
        }
        for (IndexSpec index : spec.indexes()) {
            ensureIndex(connection, spec.table(), index);
        }
    }

    private void ensureIndexIfTableExists(Connection connection, TableIndexSpec spec) {
        try {
            if (!tableExists(connection, spec.table())) {
                return;
            }
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking table {}.", spec.table(), e);
            return;
        }
        ensureIndex(connection, spec.table(), spec.index());
    }

    private void ensureIndex(Connection connection, String table, IndexSpec index) {
        try {
            if (indexExists(connection, table, index.name())) {
                return;
            }
            execute(connection, "CREATE " + (index.unique() ? "UNIQUE " : "") + "INDEX " + index.name()
                    + " ON " + table + " (" + index.columns() + ")");
            log.warn("[SchemaPatch] Table {}: created missing index {}.", table, index.name());
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/creating index {}.{}.", table, index.name(), e);
        }
    }

    private boolean indexExists(Connection connection, String table, String indexName) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String name : List.of(table, table.toUpperCase())) {
            try (ResultSet resultSet = metaData.getIndexInfo(connection.getCatalog(), null, name, false, false)) {
                while (resultSet.next()) {
                    if (indexName.equalsIgnoreCase(resultSet.getString("INDEX_NAME"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean tableExists(Connection connection, String table) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String name : List.of(table, table.toUpperCase())) {
            try (ResultSet resultSet = metaData.getTables(connection.getCatalog(), null, name, new String[]{"TABLE"})) {
                if (resultSet.next()) {
                    return true;
                }
            }
        }
        return false;
    }

    private void ensureColumn(Connection connection, ColumnSpec spec) {
        try {
            if (!columnExists(connection, spec.table(), spec.column())) {
                execute(connection, "ALTER TABLE " + spec.table() + " ADD COLUMN " + spec.column() + " " + spec.definition());
                log.warn("[SchemaPatch] Table {}: added missing column {}.", spec.table(), spec.column());
            }
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/adding column {}.{}.", spec.table(), spec.column(), e);
            return;
        }
        if (spec.backfillSql() != null) {
            backfill(connection, spec);
        }
    }

    private void convertEnumColumn(Connection connection, ColumnTypeSpec spec) {
        try {
            String typeName = columnTypeName(connection, spec.table(), spec.column());
            // MySQL 은 ENUM, H2 는 ENUM(...) 형태로 알려준다
            if (typeName == null || !typeName.toUpperCase().startsWith("ENUM")) {
                return;
            }
            execute(connection, "ALTER TABLE " + spec.table() + " MODIFY COLUMN " + spec.column() + " " + spec.definition());
            log.warn("[SchemaPatch] Changed column {}.{} from enum to {}.", spec.table(), spec.column(), spec.definition());
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/changing type of column {}.{}.", spec.table(), spec.column(), e);
        }
    }

    private void makeColumnNullable(Connection connection, ColumnTypeSpec spec) {
        try {
            if (!"NO".equalsIgnoreCase(columnNullable(connection, spec.table(), spec.column()))) {
                return;
            }
            execute(connection, "ALTER TABLE " + spec.table() + " MODIFY COLUMN " + spec.column() + " " + spec.definition());
            log.warn("[SchemaPatch] Changed column {}.{} to nullable ({}).", spec.table(), spec.column(), spec.definition());
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/changing nullability of column {}.{}.", spec.table(), spec.column(), e);
        }
    }

    private void widenColumn(Connection connection, ColumnWidenSpec spec) {
        try {
            Integer size = columnSize(connection, spec.table(), spec.column());
            if (size == null || size >= spec.length()) {
                return;
            }
            execute(connection, "ALTER TABLE " + spec.table() + " MODIFY COLUMN " + spec.column() + " " + spec.definition());
            log.warn("[SchemaPatch] Widened column {}.{} from {} to {}.", spec.table(), spec.column(), size, spec.definition());
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while checking/widening column {}.{}.", spec.table(), spec.column(), e);
        }
    }

    /**
     * 요약은 글을 저장할 때 만들어서, 요약 길이를 늘리기 전(#534)에 올린 글은 수정하기 전까지 짧게 잘린 채로 남는다.
     * 더 짧게 잘린 요약만 같은 규칙(RetrospectiveService.summarize)으로 다시 만든다. updated_at 은 건드리지 않는다.
     * 컬럼이 아직 늘어나지 않았으면 저장하다 실패하므로 건너뛰고 다음 실행 때 다시 시도한다.
     */
    private void regenerateShortRetrospectiveSummaries(Connection connection) {
        int maxLength = RetrospectiveService.SUMMARY_MAX_LENGTH;
        try {
            Integer size = columnSize(connection, "retrospective_post", "summary");
            if (size == null || size <= maxLength) {
                return;
            }
            int updated = 0;
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT id, content, summary FROM retrospective_post " +
                            "WHERE summary LIKE ? AND CHAR_LENGTH(summary) < ? AND content IS NOT NULL");
                 PreparedStatement update = connection.prepareStatement(
                         "UPDATE retrospective_post SET summary = ? WHERE id = ?")) {
                select.setString(1, "%…");
                select.setInt(2, maxLength);
                try (ResultSet rows = select.executeQuery()) {
                    while (rows.next()) {
                        String regenerated = RetrospectiveService.summarize(rows.getString("content"));
                        if (regenerated == null || regenerated.equals(rows.getString("summary"))) {
                            continue;
                        }
                        update.setString(1, regenerated);
                        update.setLong(2, rows.getLong("id"));
                        updated += update.executeUpdate();
                    }
                }
            }
            if (updated > 0) {
                log.warn("[SchemaPatch] Regenerated retrospective_post.summary ({} rows).", updated);
            }
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while regenerating retrospective_post.summary. Will retry on next run.", e);
        }
    }

    /** COLUMN_SIZE 값(문자열 컬럼이면 최대 글자 수). 컬럼이 없으면 null */
    private Integer columnSize(Connection connection, String table, String column) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String[] name : List.of(new String[]{table, column}, new String[]{table.toUpperCase(), column.toUpperCase()})) {
            try (ResultSet resultSet = metaData.getColumns(connection.getCatalog(), null, name[0], name[1])) {
                if (resultSet.next()) {
                    return resultSet.getInt("COLUMN_SIZE");
                }
            }
        }
        return null;
    }

    /** IS_NULLABLE 값(YES/NO). 컬럼이 없으면 null */
    private String columnNullable(Connection connection, String table, String column) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String[] name : List.of(new String[]{table, column}, new String[]{table.toUpperCase(), column.toUpperCase()})) {
            try (ResultSet resultSet = metaData.getColumns(connection.getCatalog(), null, name[0], name[1])) {
                if (resultSet.next()) {
                    return resultSet.getString("IS_NULLABLE");
                }
            }
        }
        return null;
    }

    /** 컬럼이 없으면 null */
    private String columnTypeName(Connection connection, String table, String column) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String[] name : List.of(new String[]{table, column}, new String[]{table.toUpperCase(), column.toUpperCase()})) {
            try (ResultSet resultSet = metaData.getColumns(connection.getCatalog(), null, name[0], name[1])) {
                if (resultSet.next()) {
                    return resultSet.getString("TYPE_NAME");
                }
            }
        }
        return null;
    }

    private void backfill(Connection connection, ColumnSpec spec) {
        try (Statement statement = connection.createStatement()) {
            int updated = statement.executeUpdate(spec.backfillSql());
            if (updated > 0) {
                log.warn("[SchemaPatch] Backfilled column {}.{} ({} rows).", spec.table(), spec.column(), updated);
            }
        } catch (Exception e) {
            log.error("[SchemaPatch] Error while backfilling column {}.{}. Will retry on next run.",
                    spec.table(), spec.column(), e);
        }
    }

    private static void execute(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private boolean columnExists(Connection connection, String table, String column) throws Exception {
        DatabaseMetaData metaData = connection.getMetaData();
        // DB 마다 식별자 대소문자 처리가 달라 소문자·대문자 모두 확인한다.
        for (String[] name : List.of(new String[]{table, column}, new String[]{table.toUpperCase(), column.toUpperCase()})) {
            try (ResultSet resultSet = metaData.getColumns(connection.getCatalog(), null, name[0], name[1])) {
                if (resultSet.next()) {
                    return true;
                }
            }
        }
        return false;
    }

    private record TableSpec(String table, String createSql, List<IndexSpec> indexes) {
        TableSpec(String table, String createSql, IndexSpec... indexes) {
            this(table, createSql, List.of(indexes));
        }
    }

    private record IndexSpec(String name, String columns, boolean unique) {
        IndexSpec(String name, String columns) {
            this(name, columns, false);
        }

        static IndexSpec unique(String name, String columns) {
            return new IndexSpec(name, columns, true);
        }
    }

    private record TableIndexSpec(String table, IndexSpec index) {
    }

    private record ColumnTypeSpec(String table, String column, String definition) {
    }

    private record ColumnWidenSpec(String table, String column, int length, String definition) {
    }

    private record ColumnSpec(String table, String column, String definition, String backfillSql) {
        ColumnSpec(String table, String column, String definition) {
            this(table, column, definition, null);
        }
    }
}