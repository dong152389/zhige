package com.zhige.common.pojo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 分页查询的排序字段描述。
 * <p>
 * 字段名支持驼峰命名，生成 SQL 时会自动转换为下划线列名，并校验列名合法性以防止 SQL 注入；
 * 排序方向未指定时默认按升序处理。
 */
@Schema(description = "分页查询的排序字段描述")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SortingField implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 升序排序方向。
     */
    public static final String ORDER_ASC = "asc";

    /**
     * 降序排序方向。
     */
    public static final String ORDER_DESC = "desc";

    /**
     * 排序字段名，支持驼峰命名（例如 {@code createdAt} 会转换为 {@code created_at}）。
     */
    @Schema(description = "排序字段名，支持驼峰命名（例如 createdAt 会转换为 created_at）", example = "createdAt", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String field;

    /**
     * 排序方向：{@link #ORDER_ASC} 升序或 {@link #ORDER_DESC} 降序，为空时默认升序。
     */
    @Schema(description = "排序方向（asc 升序或 desc 降序，为空时默认升序）", example = "desc", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String order;
}
