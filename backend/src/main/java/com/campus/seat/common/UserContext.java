package com.campus.seat.common;

public final class UserContext {
    public static class CurrentUser {
        private final Long id;
        private final String studentNo;
        private final String role;
        private final String realName;

        public CurrentUser(Long id, String studentNo, String role, String realName) {
            this.id = id;
            this.studentNo = studentNo;
            this.role = role;
            this.realName = realName;
        }

        public Long getId() {
            return id;
        }

        public String getStudentNo() {
            return studentNo;
        }

        public String getRole() {
            return role;
        }

        public String getRealName() {
            return realName;
        }

        public boolean isAdmin() {
            return "ADMIN".equals(role) || "SUPER_ADMIN".equals(role);
        }

        public boolean isSuperAdmin() {
            return "SUPER_ADMIN".equals(role);
        }
    }

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<CurrentUser>();

    private UserContext() {
    }

    public static void set(CurrentUser user) {
        HOLDER.set(user);
    }

    public static CurrentUser get() {
        return HOLDER.get();
    }

    public static CurrentUser require() {
        CurrentUser u = HOLDER.get();
        if (u == null) {
            throw new BusinessException(401, "请先登录系统");
        }
        return u;
    }

    public static void clear() {
        HOLDER.remove();
    }
}
