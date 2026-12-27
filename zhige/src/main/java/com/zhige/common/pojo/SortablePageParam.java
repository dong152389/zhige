package com.zhige.common.pojo;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serializable;
import java.util.List;

/**
 * 携带排序字段的分页查询参数。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class SortablePageParam extends PageParam implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 排序字段列表，按列表顺序依次拼接到 ORDER BY 子句。
     */
    private List<SortingField> sortingFields;
}
