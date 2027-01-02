package com.zhige.common.pojo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 通用分页查询结果。
 *
 * @param <T> 当前页记录元素类型
 */
@Schema(description = "通用分页查询结果")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 当前页数据列表。
     */
    @Schema(description = "当前页数据列表")
    private List<T> list;

    /**
     * 满足条件的总记录数。
     */
    @Schema(description = "满足条件的总记录数", example = "100")
    private Long total;

    /**
     * 构建空分页结果（空列表且总记录数为 0）。
     *
     * @param <T> 记录元素类型
     * @return 空分页结果
     */
    public static <T> PageResult<T> empty() {
        return new PageResult<>(new ArrayList<>(), 0L);
    }
}
