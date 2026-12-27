package com.example.gifserverv2.domain.user.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 바뀐 컬럼만 UPDATE해서, 서로 다른 컬럼을 바꾸는 동시 요청(예: 인증번호 연결 플래그와 프로필 갱신)이 서로를 덮어쓰지 않게 한다.
@DynamicUpdate
@Entity
@Table(name = "users")
public class UserEntity {

    public static final int MAX_NAME_LENGTH = 50;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String name;

    @Column(name = "student_number", nullable = true, length = 10)
    private String studentNumber;

    @Column(name = "student_grade")
    private String grade;

    // MySQL 에서 EnumType.STRING 은 기본으로 enum(...) 컬럼이 되어 enum 값을 추가하면 저장이 실패한다. VARCHAR 로 고정한다.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "admin_role", length = 20)
    private AdminRole adminRole;

    @Column(name = "admin_team")
    private String adminTeam;

    @Column(name = "grade_head", nullable = false, columnDefinition = "boolean default false")
    private boolean gradeHead = false;

    @Column(name = "student_council", nullable = false, columnDefinition = "boolean default false")
    private boolean studentCouncil = false;

    /** 공통 인증번호로 로그인한 적이 있는 계정. MASTER·VOID를 스스로 고를 수 없다. */
    @Column(name = "teacher_code_linked", nullable = false, columnDefinition = "boolean default false")
    private boolean teacherCodeLinked = false;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "client_role", length = 20)
    private ClientRole clientRole;

    @Column(name = "github_username", nullable = true)
    private String githubUsername;

    @Column(name = "github_avatar_url")
    private String githubAvatarUrl;

    @Column(name = "github_access_token")
    private String githubAccessToken;

    @Column(name = "github_connected_at")
    private Instant githubConnectedAt;

    /** 연동을 해제한 GitHub 아이디. 같은 계정으로 다시 연동하면 githubConnectedAt 을 이어서 쓴다. */
    @Column(name = "github_disconnected_username")
    private String githubDisconnectedUsername;

    @Column(name = "coin_balance", nullable = false, columnDefinition = "int default 0")
    private int coinBalance = 0;

    @Column(name = "major", length = 50)
    private String major;

    /** 직접 업로드한 프로필 이미지. 없으면 GitHub 아바타를 보여준다. */
    @Column(name = "profile_image_url", length = 500)
    private String profileImageUrl;

    /** 재학생이 서비스 이용약관·개인정보 처리방침에 동의한 시각. 동의하지 않았으면 null */
    @Column(name = "terms_agreed_at")
    private Instant termsAgreedAt;

    @ElementCollection
    @CollectionTable(name = "user_tech_stack", joinColumns = @JoinColumn(name = "user_id"))
    @OrderColumn(name = "sort_order")
    @Column(name = "name", nullable = false, length = 30)
    private List<String> techStacks = new ArrayList<>();

    protected UserEntity() {
    }

    public UserEntity(String email, String name, String studentNumber, Role role) {
        this.email = email;
        this.name = name;
        this.studentNumber = studentNumber;
        this.role = role;
    }

    public UserEntity(String email, String name, String studentNumber, Role role, String grade) {
        this.email = email;
        this.name = name;
        this.studentNumber = studentNumber;
        this.role = role;
        this.grade = grade;
    }

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getName() {
        return name;
    }

    public String getStudentNumber() {
        return studentNumber;
    }

    public String getGrade() {
        return grade;
    }

    public Role getRole() {
        return role;
    }

    public AdminRole getAdminRole() {
        return adminRole;
    }

    public String getAdminTeam() {
        return adminTeam;
    }

    public boolean isGradeHead() {
        return gradeHead;
    }

    public boolean isStudentCouncil() {
        return studentCouncil;
    }

    public boolean isTeacherCodeLinked() {
        return teacherCodeLinked;
    }

    public ClientRole getClientRole() {
        return clientRole;
    }

    public String getGithubUsername() {
        return githubUsername;
    }

    public String getGithubAvatarUrl() {
        return githubAvatarUrl;
    }

    public String getGithubAccessToken() {
        return githubAccessToken;
    }

    public Instant getGithubConnectedAt() {
        return githubConnectedAt;
    }

    public int getCoinBalance() {
        return coinBalance;
    }

    public String getMajor() {
        return major;
    }

    public String getProfileImageUrl() {
        return profileImageUrl;
    }

    public Instant getTermsAgreedAt() {
        return termsAgreedAt;
    }

    /** 약관 동의가 필요한 재학생(USER)만 동의 기록을 본다. 선생님·외부 사용자는 항상 true (외부 사용자는 외부 프로필에서 동의한다) */
    public boolean isTermsAgreed() {
        return getEffectiveRole() != Role.USER || termsAgreedAt != null;
    }

    /** 처음 동의한 시각을 남긴다. 이미 동의했으면 바꾸지 않는다 */
    public void agreeTerms(Instant now) {
        if (this.termsAgreedAt == null) {
            this.termsAgreedAt = now;
        }
    }

    /** 업로드한 이미지가 있으면 그것을, 없으면 GitHub 아바타를 반환한다. */
    public String getDisplayProfileImageUrl() {
        return profileImageUrl != null ? profileImageUrl : githubAvatarUrl;
    }

    public List<String> getTechStacks() {
        return Collections.unmodifiableList(techStacks);
    }

    public void updateMajor(String major) {
        this.major = major;
    }

    public void replaceTechStacks(List<String> techStacks) {
        this.techStacks.clear();
        this.techStacks.addAll(techStacks);
    }

    public void changeProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public Role getEffectiveRole() {
        if (this.adminRole != null) {
            return Role.ADMIN;
        }
        if (this.clientRole != null) {
            return Role.USER;
        }
        return this.role;
    }

    public void updateProfile(String name, String studentNumber) {
        updateProfile(name, studentNumber, this.grade);
    }

    public void updateProfile(String name, String studentNumber, String grade) {
        this.name = name;
        this.studentNumber = studentNumber;
        this.grade = grade;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public void updateAdminAdditionalInfo(AdminRole adminRole, String name, String adminTeam, boolean gradeHead) {
        this.adminRole = adminRole;
        this.name = name;
        this.adminTeam = adminTeam;
        this.gradeHead = gradeHead;
        if (adminRole != null) {
            this.role = Role.ADMIN;
        } else if (this.clientRole != null) {
            this.role = Role.USER;
        } else {
            this.role = Role.USER;
        }
    }

    /** 학생 정보 없이 선생님(ADMIN)으로만 저장된 계정에 기본 선생님 역할을 준다. */
    public void assignDefaultTeacherRoleIfMissing() {
        if (this.role == Role.ADMIN && this.adminRole == null && this.clientRole == null) {
            this.adminRole = AdminRole.DEFAULT_TEACHER;
        }
    }

    public void revokeAdminRole(Role role) {
        this.adminRole = null;
        this.adminTeam = null;
        this.gradeHead = false;
        this.role = role;
    }

    public void updateClientAdditionalInfo(ClientRole clientRole) {
        this.clientRole = clientRole;
        if (clientRole != null) {
            this.role = Role.USER;
        } else if (this.adminRole != null) {
            this.role = Role.ADMIN;
        } else {
            this.role = Role.USER;
        }
    }

    public void updateStudentCouncil(boolean studentCouncil) {
        this.studentCouncil = studentCouncil;
    }

    public void markTeacherCodeLinked() {
        this.teacherCodeLinked = true;
    }

    /** 인증번호로 만든 계정을 DataGSM 계정으로 이어 쓸 때 실제 이메일로 바꾼다. */
    public void changeEmail(String email) {
        this.email = email;
    }

    /**
     * 이름 비교·저장에 쓰는 정규화. NFC는 macOS에서 입력한 NFD 한글을 맞추기 위해서이고,
     * strip()은 NBSP를 지우지 못하므로 연속 공백을 먼저 하나로 합친다.
     */
    public static String normalizeName(String name) {
        if (name == null) {
            return "";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFC)
                .replaceAll("(?U)\\s+", " ")
                .strip();
    }

    public void updateAdminTeam(String adminTeam) {
        this.adminTeam = adminTeam;
    }

    public void updateGithubUsername(String githubUsername) {
        this.githubUsername = githubUsername;
    }

    public void updateGithubInfo(String githubUsername, String githubAvatarUrl) {
        this.githubUsername = githubUsername;
        this.githubAvatarUrl = githubAvatarUrl;
    }

    public void connectGithub(String githubUsername, String githubAvatarUrl, String githubAccessToken, Instant connectedAt) {
        String previousUsername = this.githubUsername != null ? this.githubUsername : this.githubDisconnectedUsername;
        boolean sameAccount = githubUsername != null && githubUsername.equalsIgnoreCase(previousUsername);
        if (!sameAccount || this.githubConnectedAt == null) {
            this.githubConnectedAt = connectedAt;
        }
        this.githubDisconnectedUsername = null;
        this.githubUsername = githubUsername;
        this.githubAvatarUrl = githubAvatarUrl;
        this.githubAccessToken = githubAccessToken;
    }

    public void markGithubConnectedAt(Instant connectedAt) {
        this.githubConnectedAt = connectedAt;
    }

    public void disconnectGithub() {
        if (this.githubUsername != null) {
            this.githubDisconnectedUsername = this.githubUsername;
        }
        this.githubUsername = null;
        this.githubAvatarUrl = null;
        this.githubAccessToken = null;
    }

    public void updateCoinBalance(int newCoinBalance) {
        this.coinBalance = Math.max(0, newCoinBalance);
    }
}