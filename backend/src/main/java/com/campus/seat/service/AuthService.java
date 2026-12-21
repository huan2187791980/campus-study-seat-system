package com.campus.seat.service;

import com.campus.seat.common.BusinessException;
import com.campus.seat.common.JwtUtil;
import com.campus.seat.common.PasswordUtil;
import com.campus.seat.entity.OperationLog;
import com.campus.seat.entity.RuleConfig;
import com.campus.seat.entity.User;
import com.campus.seat.mapper.OperationLogMapper;
import com.campus.seat.mapper.RuleConfigMapper;
import com.campus.seat.mapper.UserMapper;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class AuthService {
    private final UserMapper userMapper;
    private final JwtUtil jwtUtil;
    private final RuleConfigMapper ruleConfigMapper;
    private final OperationLogMapper operationLogMapper;

    public AuthService(UserMapper userMapper,
                       JwtUtil jwtUtil,
                       RuleConfigMapper ruleConfigMapper,
                       OperationLogMapper operationLogMapper) {
        this.userMapper = userMapper;
        this.jwtUtil = jwtUtil;
        this.ruleConfigMapper = ruleConfigMapper;
        this.operationLogMapper = operationLogMapper;
    }

    public Map<String, Object> login(String studentNo, String password) {
        User user = userMapper.findByStudentNo(studentNo.trim());
        if (user == null || !PasswordUtil.matches(password, user.getPasswordHash())) {
            throw new BusinessException(400, "学号/工号或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(403, "账号已被禁用，请联系自习室管理员");
        }
        String token = jwtUtil.createToken(user.getId(), user.getStudentNo(), user.getRole(), user.getRealName());
        Map<String, Object> res = new HashMap<String, Object>();
        res.put("token", token);
        res.put("user", sanitizeUser(user));
        return res;
    }

    public Map<String, Object> register(String studentNo, String password, String realName, String college, String majorClass, String phone) {
        String sno = studentNo.trim();
        if (userMapper.findByStudentNo(sno) != null) {
            throw new BusinessException("该学号已注册，请直接登录");
        }
        User user = new User();
        user.setStudentNo(sno);
        user.setPasswordHash(PasswordUtil.hash(password));
        user.setRealName(realName.trim());
        user.setCollege(college == null ? "" : college.trim());
        user.setMajorClass(majorClass == null ? "" : majorClass.trim());
        user.setPhone(phone == null ? "" : phone.trim());
        user.setRole("STUDENT");
        user.setCreditScore(100);
        user.setStatus(1);
        user.setPreferTags("靠窗,电源");
        userMapper.insert(user);
        recordLog(user.getId(), user.getRealName(), "REGISTER", "USER", String.valueOf(user.getId()), "新学生账号注册");
        return login(sno, password);
    }

    public Map<String, Object> getProfile(Long userId) {
        User user = userMapper.findById(userId);
        if (user == null) {
            throw new BusinessException(404, "用户不存在");
        }
        return sanitizeUser(user);
    }

    public void updatePreferTags(Long userId, String preferTags) {
        userMapper.updatePreferTags(userId, preferTags == null ? "" : preferTags.trim());
    }

    public void resetPassword(String studentNo, String realName, String phone, String newPassword) {
        String sno = studentNo == null ? "" : studentNo.trim();
        User user = userMapper.findByStudentNo(sno);
        if (user == null) {
            throw new BusinessException(400, "未找到该学号对应的账号");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException(403, "账号已被禁用，请联系管理员处理");
        }
        if (!"STUDENT".equals(user.getRole())) {
            throw new BusinessException(400, "管理员账号请通过信息化中心重置密码");
        }
        if (realName == null || !realName.trim().equals(user.getRealName())) {
            throw new BusinessException(400, "学号与姓名核验不匹配");
        }
        String storedPhone = user.getPhone() == null ? "" : user.getPhone().trim();
        if (!storedPhone.isEmpty()) {
            String inputPhone = phone == null ? "" : phone.trim();
            boolean exactMatch = storedPhone.equals(inputPhone);
            boolean tail4Match = inputPhone.length() == 4 && storedPhone.endsWith(inputPhone);
            if (!exactMatch && !tail4Match) {
                throw new BusinessException(400, "预留手机号核验未通过（可输入完整手机号或后 4 位）");
            }
        }
        if (newPassword == null || newPassword.length() < 6) {
            throw new BusinessException(400, "新密码长度至少 6 位");
        }
        userMapper.updatePasswordHash(user.getId(), PasswordUtil.hash(newPassword));
        recordLog(user.getId(), user.getRealName(), "RESET_PASSWORD", "USER", String.valueOf(user.getId()), "学生通过身份核验自助重置密码");
    }

    public Map<String, String> getRuleMap() {
        List<RuleConfig> list = ruleConfigMapper.findAll();
        Map<String, String> map = new HashMap<String, String>();
        for (RuleConfig rc : list) {
            map.put(rc.getConfigKey(), rc.getConfigValue());
        }
        return map;
    }

    public int getRuleInt(String key, int defaultVal) {
        RuleConfig rc = ruleConfigMapper.findByKey(key);
        if (rc == null || rc.getConfigValue() == null) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(rc.getConfigValue().trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    public void recordLog(Long userId, String operatorName, String action, String targetType, String targetId, String detail) {
        OperationLog log = new OperationLog();
        log.setUserId(userId);
        log.setOperatorName(operatorName);
        log.setAction(action);
        log.setTargetType(targetType);
        log.setTargetId(targetId);
        log.setDetail(detail);
        operationLogMapper.insert(log);
    }

    public Map<String, Object> sanitizeUser(User user) {
        Map<String, Object> map = new HashMap<String, Object>();
        map.put("id", user.getId());
        map.put("studentNo", user.getStudentNo());
        map.put("maskedStudentNo", maskStudentNo(user.getStudentNo()));
        map.put("realName", user.getRealName());
        map.put("college", user.getCollege());
        map.put("majorClass", user.getMajorClass());
        map.put("phone", maskPhone(user.getPhone()));
        map.put("role", user.getRole());
        map.put("creditScore", user.getCreditScore());
        map.put("status", user.getStatus());
        map.put("preferTags", user.getPreferTags());
        return map;
    }

    public String maskStudentNo(String sno) {
        if (sno == null || sno.length() <= 6) {
            return sno;
        }
        return sno.substring(0, 4) + "****" + sno.substring(sno.length() - 4);
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone == null ? "" : phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
