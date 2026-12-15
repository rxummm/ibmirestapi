package com.example.ibmirestapi.module.orders;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrdersMapper extends BaseMapper<Order> {

    /**
     * 按条件统计订单数（XML 实现）。
     */
    long countOrders(@Param("q") OrderQuery query);

    /**
     * 按条件查询订单（XML 实现，支持 OFFSET 分页或 keyset 游标）。
     */
    List<Order> selectOrders(@Param("q") OrderQuery query);
}
