package com.zhige.common.pojo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.util.List;

/**
 * 携带排序字段的分页查询参数。
 */
@Schema(description = "携带排序字段的分页查询参数")
@Data
@EqualsAndHashCode(callSuper = true)
public class SortablePageParam extends PageParam implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 排序字段列表，按列表顺序依次拼接到 ORDER BY 子句。
     */
    @Schema(description = "排序字段列表，按列表顺序依次拼接到 ORDER BY 子句", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private List<SortingField> sortingFields;
}
