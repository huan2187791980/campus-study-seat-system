package com.campus.seat.mapper;

import com.campus.seat.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface UserMapper {
    User findById(@Param("id") Long id);
    User findByStudentNo(@Param("studentNo") String studentNo);
    List<User> findAll(@Param("role") String role, @Param("keyword") String keyword);
    int insert(User user);
    int updateCreditScore(@Param("id") Long id, @Param("creditScore") Integer creditScore);
    int updatePasswordHash(@Param("id") Long id, @Param("passwordHash") String passwordHash);
    int updateStatus(@Param("id") Long id, @Param("status") Integer status);
    int updatePreferTags(@Param("id") Long id, @Param("preferTags") String preferTags);
}
