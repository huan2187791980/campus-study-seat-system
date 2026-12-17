package com.campus.seat.mapper;

import com.campus.seat.entity.RuleConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface RuleConfigMapper {
    List<RuleConfig> findAll();
    RuleConfig findByKey(@Param("configKey") String configKey);
    int updateValue(@Param("configKey") String configKey, @Param("configValue") String configValue);
}
