package com.campus.seat.controller;

import com.campus.seat.common.RequireRole;
import com.campus.seat.common.Result;
import com.campus.seat.common.UserContext;
import com.campus.seat.service.AuthService;
import org.springframework.web.bind.annotation.*;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public static class LoginReq {
        @NotBlank(message = "请输入学号或工号")
        private String studentNo;
        @NotBlank(message = "请输入密码")
        private String password;

        public String getStudentNo() { return studentNo; }
        public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
    }

    public static class RegisterReq {
        @NotBlank(message = "学号不能为空")
        private String studentNo;
        @NotBlank(message = "密码不能为空")
        @Size(min = 6, max = 32, message = "密码长度需在6-32位之间")
        private String password;
        @NotBlank(message = "姓名不能为空")
        private String realName;
        private String college;
        private String majorClass;
        private String phone;

        public String getStudentNo() { return studentNo; }
        public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
        public String getPassword() { return password; }
        public void setPassword(String password) { this.password = password; }
        public String getRealName() { return realName; }
        public void setRealName(String realName) { this.realName = realName; }
        public String getCollege() { return college; }
        public void setCollege(String college) { this.college = college; }
        public String getMajorClass() { return majorClass; }
        public void setMajorClass(String majorClass) { this.majorClass = majorClass; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
    }

    public static class ResetPasswordReq {
        @NotBlank(message = "学号不能为空")
        private String studentNo;
        @NotBlank(message = "姓名不能为空")
        private String realName;
        private String phone;
        @NotBlank(message = "新密码不能为空")
        @Size(min = 6, max = 32, message = "新密码长度需在6-32位之间")
        private String newPassword;

        public String getStudentNo() { return studentNo; }
        public void setStudentNo(String studentNo) { this.studentNo = studentNo; }
        public String getRealName() { return realName; }
        public void setRealName(String realName) { this.realName = realName; }
        public String getPhone() { return phone; }
        public void setPhone(String phone) { this.phone = phone; }
        public String getNewPassword() { return newPassword; }
        public void setNewPassword(String newPassword) { this.newPassword = newPassword; }
    }

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@Valid @RequestBody LoginReq req) {
        return Result.ok("登录成功", authService.login(req.getStudentNo(), req.getPassword()));
    }

    @PostMapping("/register")
    public Result<Map<String, Object>> register(@Valid @RequestBody RegisterReq req) {
        return Result.ok("注册成功", authService.register(
                req.getStudentNo(), req.getPassword(), req.getRealName(),
                req.getCollege(), req.getMajorClass(), req.getPhone()));
    }

    @PostMapping("/reset-password")
    public Result<Void> resetPassword(@Valid @RequestBody ResetPasswordReq req) {
        authService.resetPassword(req.getStudentNo(), req.getRealName(), req.getPhone(), req.getNewPassword());
        return Result.ok("密码已重置，请使用新密码登录", null);
    }

    @RequireRole
    @GetMapping("/me")
    public Result<Map<String, Object>> me() {
        return Result.ok(authService.getProfile(UserContext.require().getId()));
    }

    @RequireRole
    @PutMapping("/preferences")
    public Result<Void> updatePreferences(@RequestBody Map<String, String> body) {
        authService.updatePreferTags(UserContext.require().getId(), body.get("preferTags"));
        return Result.ok("偏好已保存", null);
    }

    @GetMapping("/rules")
    public Result<Map<String, String>> publicRules() {
        return Result.ok(authService.getRuleMap());
    }
}
