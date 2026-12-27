package com.zhige.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 通用分页查询响应视图对象。
 *
 * @param <T> 当前页记录元素类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageVO<T> {

    private List<T> records;
    private long total;
    private long page;
    private long size;

    /**
     * 根据记录列表与分页元数据构建分页响应对象。
     *
     * @param records 当前页数据列表
     * @param total   满足条件的总记录数
     * @param page    当前页码
     * @param size    每页记录数
     * @param <T>     记录元素类型
     * @return 封装后的分页响应对象
     */
    public static <T> PageVO<T> of(List<T> records, long total, long page, long size) {
        return new PageVO<>(records, total, page, size);
    }
}
