package com.zhige.common.pojo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 通用分页查询参数。
 * <p>
 * 页码从 1 开始，默认每页 10 条；当每页条数设置为 {@link #PAGE_SIZE_NONE} 时，表示不分页并查询全部满足条件的数据。
 */
@Schema(description = "通用分页查询参数")
@Data
public class PageParam implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 默认页码。
     */
    private static final Integer PAGE_NO = 1;

    /**
     * 默认每页条数。
     */
    private static final Integer PAGE_SIZE = 10;

    /**
     * 不分页标识：当每页条数为该值时，表示不分页、直接查询全部满足条件的数据。
     */
    public static final Integer PAGE_SIZE_NONE = -1;

    /**
     * 页码，从 1 开始，默认第 1 页。
     */
    @Schema(description = "页码，从 1 开始，默认第 1 页", example = "1", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Integer pageNo = PAGE_NO;

    /**
     * 每页条数，默认 10 条；传入 {@link #PAGE_SIZE_NONE} 表示不分页。
     */
    @Schema(description = "每页条数，默认 10 条；传入 -1 表示不分页并查询全部", example = "10", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private Integer pageSize = PAGE_SIZE;

    /**
     * 获取页码，当字段为空时回退为默认的第 1 页。
     *
     * @return 页码（从 1 开始）
     */
    public Integer getPageNo() {
        return pageNo == null ? PAGE_NO : pageNo;
    }

    /**
     * 获取每页条数，当字段为空时回退为默认的 10 条。
     *
     * @return 每页条数；{@link #PAGE_SIZE_NONE} 表示不分页
     */
    public Integer getPageSize() {
        return pageSize == null ? PAGE_SIZE : pageSize;
    }
}
