package com.hottopik.dto; // gói com.hottopik.dto

import java.io.Serializable; // cho phép tuần tự hoá
import java.time.LocalDateTime; // ngày giờ

// DTO lưu thông tin tài khoản người dùng trong phiên đăng nhập (HttpSession) và các màn hình quản trị/vận hành.
// ===== UserDTO: NGƯỜI DÙNG ĐANG ĐĂNG NHẬP (LƯU TRONG SESSION "LOGGED_IN_USER") =====
// Tạo ở UserService / AuthController khi đăng nhập; đọc qua AuthHelper ở mọi controller và interceptor
public class UserDTO implements Serializable { // class DTO
    private static final long serialVersionUID = 1L; // phiên bản tuần tự hoá (DTO có thể lưu trong session)

    private Integer leafCount; // số lá (thành tích)
    private java.util.List<String> permissions; // danh sách quyền
    public Integer getLeafCount() { return leafCount != null ? leafCount : 0; } // getter leafCount
    public void setLeafCount(Integer value) { leafCount = value; } // setter số lá
    public Integer getStreakDays() { return getStudiedDays(); } // getter streakDays
    public void setStreakDays(Integer value) { setStudiedDays(value); } // chuỗi ngày học = số ngày đã học
    public java.util.List<String> getPermissions() { return permissions; } // getter quyền
    public void setPermissions(java.util.List<String> value) { permissions = value; } // setter quyền
    // Alias kiểm tra tài khoản có phải vai trò Giáo viên (Mentor) hay không.
    public boolean isTeacher() { return isMentor(); } // getter teacher

    private Long id; // id (khoá chính)
    private String username; // tên đăng nhập
    private String email; // email
    private String password; // mật khẩu (đã băm)
    private String fullName; // họ tên
    private String role; // ROLE_ADMIN, ROLE_CONTENT_MANAGER, ROLE_OPERATION_MANAGER, ROLE_VIP, ROLE_USER
    private String roleName; // Quản trị viên, Content Manager, Operation Manager, VIP Learner, Học viên
    private String status; // ACTIVE, LOCKED
    private String avatar; // ảnh đại diện
    private String phone; // số điện thoại
    private String targetLevel; // cấp TOPIK mục tiêu
    private String currentLevel; // cấp TOPIK hiện tại
    private boolean isVip; // VIP
    private String vipPackage; // gói VIP
    private LocalDateTime vipExpireAt; // lúc hết hạn VIP
    private Integer coinBalance = 0; // số dư xu (mặc định 0)
    private Integer studiedDays = 0; // số ngày đã học
    private LocalDateTime createdAt; // thời điểm tạo
    private LocalDateTime lockedUntil; // khoá đến
    private String lockReason; // lý do khoá
    private boolean pendingPermanentLock = false; // đang chờ khoá vĩnh viễn
    private String bio; // giới thiệu bản thân
    private String specialty; // chuyên môn (giáo viên)
    private String timezone = "Asia/Ho_Chi_Minh"; // múi giờ
    private Integer dailyGoalMinutes = 20; // mục tiêu phút / ngày

    public String getBio() { return bio; } // getter bio
    public void setBio(String bio) { this.bio = bio; } // setter bio

    public String getSpecialty() { return specialty; } // getter specialty
    public void setSpecialty(String specialty) { this.specialty = specialty; } // setter specialty

    public String getTimezone() { return timezone != null ? timezone : "Asia/Ho_Chi_Minh"; } // getter timezone
    public void setTimezone(String timezone) { this.timezone = timezone; } // setter timezone

    public Integer getDailyGoalMinutes() { return dailyGoalMinutes != null ? dailyGoalMinutes : 20; } // getter dailyGoalMinutes
    public void setDailyGoalMinutes(Integer dailyGoalMinutes) { this.dailyGoalMinutes = dailyGoalMinutes; } // setter dailyGoalMinutes

    public Integer getCoinBalance() { return coinBalance != null ? coinBalance : 0; } // getter coinBalance
    public void setCoinBalance(Integer coinBalance) { this.coinBalance = coinBalance; } // setter coinBalance

    public Integer getStudiedDays() { return studiedDays != null ? studiedDays : 0; } // getter studiedDays
    public void setStudiedDays(Integer studiedDays) { this.studiedDays = studiedDays; } // setter studiedDays

    public UserDTO() { // constructor rỗng (JPA / Spring cần)
    }

    public UserDTO(Long id, String username, String email, String password, String fullName, // constructor đầy đủ
                   String role, String roleName, String status, String avatar, String phone, // vai trò, trạng thái, ảnh, điện thoại
                   String targetLevel, String currentLevel, boolean isVip, String vipPackage) { // cấp mục tiêu, cấp hiện tại, VIP, gói VIP
        this.id = id; // gán id
        this.username = username; // gán username
        this.email = email; // gán email
        this.password = password; // gán password
        this.fullName = fullName; // gán fullName
        this.role = role; // gán role
        this.roleName = roleName; // gán roleName
        this.status = status; // gán status
        this.avatar = avatar; // gán avatar
        this.phone = phone; // gán phone
        this.targetLevel = targetLevel; // gán targetLevel
        this.currentLevel = currentLevel; // gán currentLevel
        this.isVip = isVip; // gán isVip
        this.vipPackage = vipPackage; // gán vipPackage
        this.createdAt = LocalDateTime.now(); // ngày tạo = bây giờ
    }

    public Long getId() { return id; } // getter id
    public void setId(Long id) { this.id = id; } // setter id

    public String getUsername() { return username; } // getter username
    public void setUsername(String username) { this.username = username; } // setter username

    public String getEmail() { return email; } // getter email
    public void setEmail(String email) { this.email = email; } // setter email

    public String getPassword() { return password; } // getter password
    public void setPassword(String password) { this.password = password; } // setter password

    public String getFullName() { return fullName; } // getter fullName
    public void setFullName(String fullName) { this.fullName = fullName; } // setter fullName

    // Trả về mã vai trò chuẩn hóa kèm tiền tố ROLE_ (tự động phân biệt ROLE_VIP / ROLE_USER cho STUDENT).
    // ===== VAI TRÒ DẠNG ROLE_* (CHO GIAO DIỆN CŨ) =====
    public String getRole() { // getter role
        if (role == null) return "ROLE_USER"; // null -> ROLE_USER
        if (role.startsWith("ROLE_")) return role; // đã có tiền tố
        switch (role.toUpperCase()) { // theo vai trò
            case "ADMIN": return "ROLE_ADMIN"; // Admin
            case "CONTENT_MANAGER": return "ROLE_CONTENT_MANAGER"; // Content Manager
            case "OPERATION_MANAGER": return "ROLE_OPERATION_MANAGER"; // Operation Manager
            case "MENTOR": return "ROLE_TEACHER"; // Giáo viên
            case "STUDENT": return isVip ? "ROLE_VIP" : "ROLE_USER"; // Học viên: VIP hoặc USER
            default: return "ROLE_" + role.toUpperCase(); // khác
        }
    }

    // Trả về mã vai trò gốc lưu trong DB (không có tiền tố ROLE_).
    // ===== VAI TRÒ GỐC (STUDENT / MENTOR / ...) =====
    public String getRawRole() { // getter rawRole
        if (role == null) return "STUDENT"; // null -> STUDENT
        if (role.startsWith("ROLE_")) { // dạng ROLE_*
            String r = role.substring(5); // bỏ tiền tố
            if ("TEACHER".equals(r)) return "MENTOR"; // TEACHER -> MENTOR
            if ("USER".equals(r) || "VIP".equals(r)) return "STUDENT"; // USER / VIP -> STUDENT
            return r; // trả r
        }
        return role; // trả role
    }

    public void setRole(String role) { this.role = role; } // setter role

    public String getRoleName() { return roleName; } // getter roleName
    public void setRoleName(String roleName) { this.roleName = roleName; } // setter roleName

    public String getStatus() { return status; } // getter status
    public void setStatus(String status) { this.status = status; } // setter status

    public String getAvatar() { return avatar; } // getter avatar
    public void setAvatar(String avatar) { this.avatar = avatar; } // setter avatar

    public String getPhone() { return phone; } // getter phone
    public void setPhone(String phone) { this.phone = phone; } // setter phone

    public String getTargetLevel() { return targetLevel; } // getter targetLevel
    public void setTargetLevel(String targetLevel) { this.targetLevel = targetLevel; } // setter targetLevel

    public String getCurrentLevel() { return currentLevel; } // getter currentLevel
    public void setCurrentLevel(String currentLevel) { this.currentLevel = currentLevel; } // setter currentLevel

    public boolean isVip() { return isVip; } // getter vip
    public void setVip(boolean vip) { isVip = vip; } // setter VIP (SubscriptionSessionInterceptor gọi)

    public String getVipPackage() { return vipPackage; } // getter vipPackage
    public void setVipPackage(String vipPackage) { this.vipPackage = vipPackage; } // setter vipPackage

    // ===== TÊN HIỂN THỊ =====
    public String getDisplayName() { // getter displayName
        return fullName != null ? fullName : username; // họ tên, không có thì tên đăng nhập
    }

    public void setDisplayName(String displayName) { // setter displayName
        this.fullName = displayName; // gán họ tên
    }

    // Kiểm tra tài khoản có quyền Quản trị viên (Admin).
    // ===== KIỂM TRA VAI TRÒ (RoleSecurityInterceptor, controller gọi) =====
    public boolean isAdmin() { // getter admin
        return "ADMIN".equalsIgnoreCase(role) || "ROLE_ADMIN".equalsIgnoreCase(role); // Admin
    }

    // Kiểm tra tài khoản có quyền Giảng viên chấm bài (Mentor/Teacher).
    public boolean isMentor() { // getter mentor
        return "MENTOR".equalsIgnoreCase(role) || "ROLE_TEACHER".equalsIgnoreCase(role); // Giáo viên
    }

    // Kiểm tra tài khoản có quyền Quản lý nội dung (Content Manager).
    public boolean isContentManager() { // getter contentManager
        return "CONTENT_MANAGER".equalsIgnoreCase(role) || "ROLE_CONTENT_MANAGER".equalsIgnoreCase(role); // Content Manager
    }

    // Kiểm tra tài khoản có quyền Quản lý vận hành (Operation Manager).
    public boolean isOperationManager() { // getter operationManager
        return "OPERATION_MANAGER".equalsIgnoreCase(role) || "ROLE_OPERATION_MANAGER".equalsIgnoreCase(role); // Operation Manager
    }

    // Kiểm tra tài khoản có phải Học viên (thường hoặc VIP).
    public boolean isStudent() { // getter student
        return "STUDENT".equalsIgnoreCase(role) || "ROLE_USER".equalsIgnoreCase(role) || "ROLE_VIP".equalsIgnoreCase(role); // Học viên
    }

    public LocalDateTime getLockedUntil() { return lockedUntil; } // getter lockedUntil
    public void setLockedUntil(LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; } // setter lockedUntil

    public String getLockReason() { return lockReason; } // getter lockReason
    public void setLockReason(String lockReason) { this.lockReason = lockReason; } // setter lockReason

    // Kiểm tra tài khoản có đang bị khóa vĩnh viễn hay không.
    // ===== KHOÁ VĨNH VIỄN? =====
    public boolean isPermanentlyLocked() { // getter permanentlyLocked
        return "LOCKED".equalsIgnoreCase(status) && (lockedUntil == null || lockedUntil.isAfter(LocalDateTime.now().plusYears(1))); // LOCKED và hạn khoá > 1 năm (hoặc không có hạn)
    }

    // Định dạng thời hạn khóa tài khoản để hiển thị lên giao diện ("Vĩnh viễn" hoặc dd/MM/yyyy HH:mm).
    // ===== HẠN KHOÁ DẠNG CHỮ =====
    public String getFormattedLockedUntil() { // getter formattedLockedUntil
        if (lockedUntil == null) return null; // không khoá
        if (isPermanentlyLocked()) return "Vĩnh viễn"; // vĩnh viễn
        return lockedUntil.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")); // dd/MM/yyyy HH:mm
    }

    public boolean isPendingPermanentLock() { return pendingPermanentLock; } // getter pendingPermanentLock
    public void setPendingPermanentLock(boolean pendingPermanentLock) { this.pendingPermanentLock = pendingPermanentLock; } // setter pendingPermanentLock

    public LocalDateTime getVipExpireAt() { return vipExpireAt; } // getter vipExpireAt
    public void setVipExpireAt(LocalDateTime vipExpireAt) { this.vipExpireAt = vipExpireAt; } // setter vipExpireAt

    // Định dạng ngày hết hạn gói VIP để hiển thị ("Trọn đời", "Chưa kích hoạt" hoặc dd/MM/yyyy HH:mm).
    // ===== HẠN VIP DẠNG CHỮ =====
    public String getFormattedVipExpireAt() { // getter formattedVipExpireAt
        if (vipExpireAt == null) { // không có ngày hết hạn
            return isVip ? "Trọn đời" : "Chưa kích hoạt"; // VIP trọn đời hoặc chưa kích hoạt
        }
        return vipExpireAt.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")); // dd/MM/yyyy HH:mm
    }

    public LocalDateTime getCreatedAt() { return createdAt; } // getter createdAt
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; } // setter createdAt
}
