package com.zhige.common.mybatis.core.util;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.OrderItem;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.pojo.PageParam;
import com.zhige.common.pojo.SortingField;
import lombok.extern.slf4j.Slf4j;

import java.util.Collection;
import java.util.regex.Pattern;

/**
 * MyBatis-Plus 分页与排序辅助工具类。
 * <p>
 * 负责将 {@link PageParam}、{@link SortingField} 转换为 MyBatis-Plus 分页对象或 Wrapper 排序条件；
 * 所有排序字段名均会做驼峰转下划线及白名单字符校验，避免 ORDER BY 拼接产生 SQL 注入风险。
 */
@Slf4j
public final class MyBatisUtils {

    /**
     * 安全列名模式：仅允许字母、数字、下划线，以及可选的表别名点号分隔。
     */
    private static final Pattern SAFE_COLUMN_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+(?:\\.[a-zA-Z0-9_]+)*$");

    /**
     * 私有构造方法，防止工具类被实例化。
     */
    private MyBatisUtils() {
    }

    /**
     * 构建不带排序条件的 MyBatis-Plus 分页对象。
     *
     * @param pageParam 分页参数
     * @param <T>       分页记录类型
     * @return MyBatis-Plus 分页对象
     */
    public static <T> Page<T> buildPage(PageParam pageParam) {
        return buildPage(pageParam, null);
    }

    /**
     * 构建 MyBatis-Plus 分页对象，并将排序字段转换为 ORDER BY 条件。
     * <p>
     * 排序字段会先转换为下划线列名并校验合法性；非法字段名或无法识别的排序方向会被忽略并输出中文警告日志。
     *
     * @param pageParam     分页参数（页码与每页条数）
     * @param sortingFields 排序字段集合，可为空
     * @param <T>           分页记录类型
     * @return MyBatis-Plus 分页对象
     */
    public static <T> Page<T> buildPage(PageParam pageParam, Collection<SortingField> sortingFields) {
        Page<T> page = new Page<>(pageParam.getPageNo(), pageParam.getPageSize());
        // 关闭关联查询 count 语句的自动优化，避免 MPJ 连表分页统计总数时生成错误的 count SQL
        page.setOptimizeJoinOfCountSql(false);
        if (CollUtil.isEmpty(sortingFields)) {
            return page;
        }
        for (SortingField sortingField : sortingFields) {
            if (sortingField == null) {
                continue;
            }
            String column = resolveSafeColumn(sortingField.getField());
            Boolean asc = resolveAsc(sortingField.getOrder());
            if (column == null || asc == null) {
                continue;
            }
            page.addOrder(asc ? OrderItem.asc(column) : OrderItem.desc(column));
        }
        return page;
    }

    /**
     * 为不分页查询的 Wrapper 追加排序条件。
     * <p>
     * 支持 {@link QueryWrapper} 与 {@link LambdaQueryWrapper} 两种包装器：
     * 前者通过原生排序 API 追加，后者通过末尾拼接 {@code ORDER BY} 子句实现。
     * 注意：对 {@link LambdaQueryWrapper} 追加排序时，要求其尚未设置自定义的 {@code last} 片段。
     *
     * @param queryWrapper  查询条件包装器
     * @param sortingFields 排序字段集合，可为空
     * @param <T>           实体类型
     * @throws IllegalArgumentException 传入不支持的包装器类型时抛出
     */
    public static <T> void addOrder(Wrapper<T> queryWrapper, Collection<SortingField> sortingFields) {
        if (queryWrapper == null || CollUtil.isEmpty(sortingFields)) {
            return;
        }
        if (queryWrapper instanceof QueryWrapper<?> rawQueryWrapper) {
            @SuppressWarnings("unchecked")
            QueryWrapper<T> query = (QueryWrapper<T>) rawQueryWrapper;
            appendStringColumnOrder(query, sortingFields);
            return;
        }
        if (queryWrapper instanceof LambdaQueryWrapper<?> rawLambdaWrapper) {
            @SuppressWarnings("unchecked")
            LambdaQueryWrapper<T> lambdaQuery = (LambdaQueryWrapper<T>) rawLambdaWrapper;
            appendLastOrder(lambdaQuery, sortingFields);
            return;
        }
        throw new IllegalArgumentException("暂不支持的查询包装器类型：" + queryWrapper.getClass().getName());
    }

    /**
     * 向 {@link QueryWrapper} 追加字符串列排序条件。
     *
     * @param query         字符串列查询包装器
     * @param sortingFields 排序字段集合
     * @param <T>           实体类型
     */
    private static <T> void appendStringColumnOrder(QueryWrapper<T> query, Collection<SortingField> sortingFields) {
        for (SortingField sortingField : sortingFields) {
            if (sortingField == null) {
                continue;
            }
            String column = resolveSafeColumn(sortingField.getField());
            Boolean asc = resolveAsc(sortingField.getOrder());
            if (column == null || asc == null) {
                continue;
            }
            query.orderBy(true, asc, column);
        }
    }

    /**
     * 通过 {@code last} 片段向 {@link LambdaQueryWrapper} 追加 ORDER BY 排序条件。
     *
     * @param lambdaQuery   Lambda 查询包装器
     * @param sortingFields 排序字段集合
     * @param <T>           实体类型
     */
    private static <T> void appendLastOrder(LambdaQueryWrapper<T> lambdaQuery, Collection<SortingField> sortingFields) {
        StringBuilder orderBy = new StringBuilder();
        for (SortingField sortingField : sortingFields) {
            if (sortingField == null) {
                continue;
            }
            String column = resolveSafeColumn(sortingField.getField());
            Boolean asc = resolveAsc(sortingField.getOrder());
            if (column == null || asc == null) {
                continue;
            }
            if (orderBy.length() > 0) {
                orderBy.append(", ");
            }
            orderBy.append(column).append(asc ? " ASC" : " DESC");
        }
        if (orderBy.length() > 0) {
            lambdaQuery.last("ORDER BY " + orderBy);
        }
    }

    /**
     * 将驼峰排序字段转换为下划线列名并校验安全性。
     *
     * @param field 原始排序字段名
     * @return 合法的下划线列名；字段为空或包含非法字符时返回 {@code null}
     */
    private static String resolveSafeColumn(String field) {
        if (StrUtil.isBlank(field)) {
            log.warn("排序字段为空，已忽略该排序条件");
            return null;
        }
        String column = StrUtil.toUnderlineCase(StrUtil.trim(field));
        if (!SAFE_COLUMN_NAME_PATTERN.matcher(column).matches()) {
            log.warn("排序字段 {} 包含非法字符，已忽略该排序条件", field);
            return null;
        }
        return column;
    }

    /**
     * 解析排序方向，未指定方向时默认升序。
     *
     * @param order 排序方向字符串
     * @return {@code true} 表示升序，{@code false} 表示降序；无法识别时返回 {@code null}
     */
    private static Boolean resolveAsc(String order) {
        if (StrUtil.isBlank(order) || StrUtil.equalsIgnoreCase(order, SortingField.ORDER_ASC)) {
            return Boolean.TRUE;
        }
        if (StrUtil.equalsIgnoreCase(order, SortingField.ORDER_DESC)) {
            return Boolean.FALSE;
        }
        log.warn("排序方向 {} 无法识别，已忽略该排序条件", order);
        return null;
    }
}
