package com.example.ibmirestapi.module.calendar;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CalendarMapper extends BaseMapper<CalendarEntry> {
}
