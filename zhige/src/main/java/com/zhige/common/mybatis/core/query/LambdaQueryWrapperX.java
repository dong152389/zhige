package com.zhige.common.mybatis.core.query;

import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * 拓展 MyBatis-Plus {@link LambdaQueryWrapper} 的 Lambda 查询包装器。
 * <p>
 * 在原生能力基础上增加 {@code xxxIfPresent} 系列方法：当入参为空（{@code null}、空白字符串或空集合）时自动跳过该条件，
 * 简化动态查询条件的拼装；同时重写常用父类方法，使链式调用保持返回当前扩展类型。
 *
 * @param <T> 实体数据类型
 */
public class LambdaQueryWrapperX<T> extends LambdaQueryWrapper<T> {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 当模糊匹配值不为空白字符串时追加两侧模糊条件 {@code column LIKE %val%}。
     *
     * @param column 实体字段引用
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> likeIfPresent(SFunction<@NonNull T, ?> column, @Nullable String val) {
        if (StringUtils.hasText(val)) {
            return (LambdaQueryWrapperX<T>) super.like(column, val);
        }
        return this;
    }

    /**
     * 当模糊匹配值不为空白字符串时追加右模糊条件 {@code column LIKE val%}。
     *
     * @param column 实体字段引用
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> likeRightIfPresent(SFunction<@NonNull T, ?> column, @Nullable String val) {
        if (StringUtils.hasText(val)) {
            return (LambdaQueryWrapperX<T>) super.likeRight(column, val);
        }
        return this;
    }

    /**
     * 当候选值集合非空时追加 {@code IN} 条件。
     *
     * @param column 实体字段引用
     * @param values 候选值集合，为 {@code null} 或空集合时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> inIfPresent(SFunction<@NonNull T, ?> column, @Nullable Collection<?> values) {
        if (ObjectUtil.isAllNotEmpty(values) && !ArrayUtil.isEmpty(values)) {
            return (LambdaQueryWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当候选值数组非空时追加 {@code IN} 条件。
     *
     * @param column 实体字段引用
     * @param values 候选值数组，为 {@code null} 或空数组时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> inIfPresent(SFunction<@NonNull T, ?> column, Object @Nullable ... values) {
        if (ObjectUtil.isAllNotEmpty(values) && !ArrayUtil.isEmpty(values)) {
            return (LambdaQueryWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加等值条件 {@code column = val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为空（{@code null}、空字符串、空集合等）时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> eqIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (ObjectUtil.isNotEmpty(val)) {
            return (LambdaQueryWrapperX<T>) super.eq(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加不等条件 {@code column <> val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为空时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> neIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (ObjectUtil.isNotEmpty(val)) {
            return (LambdaQueryWrapperX<T>) super.ne(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加大于条件 {@code column > val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> gtIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (val != null) {
            return (LambdaQueryWrapperX<T>) super.gt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加大于等于条件 {@code column >= val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> geIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (val != null) {
            return (LambdaQueryWrapperX<T>) super.ge(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加小于条件 {@code column < val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> ltIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (val != null) {
            return (LambdaQueryWrapperX<T>) super.lt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加小于等于条件 {@code column <= val}。
     *
     * @param column 实体字段引用
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> leIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        if (val != null) {
            return (LambdaQueryWrapperX<T>) super.le(column, val);
        }
        return this;
    }

    /**
     * 根据区间上下界拼装范围条件。
     * <p>
     * 上下界均存在时生成闭区间 {@code BETWEEN}；仅下界存在时退化为 {@code >=}；仅上界存在时退化为 {@code <=}；
     * 两者均不存在时跳过该条件。
     *
     * @param column 实体字段引用
     * @param val1   区间下界，可为 {@code null}
     * @param val2   区间上界，可为 {@code null}
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> betweenIfPresent(SFunction<@NonNull T, ?> column, @Nullable Object val1, @Nullable Object val2) {
        if (val1 != null && val2 != null) {
            return (LambdaQueryWrapperX<T>) super.between(column, val1, val2);
        }
        if (val1 != null) {
            return ge(column, val1);
        }
        if (val2 != null) {
            return le(column, val2);
        }
        return this;
    }

    /**
     * 从区间值数组 {@code values[0]}、{@code values[1]} 中读取上下界并拼装范围条件。
     *
     * @param column 实体字段引用
     * @param values 区间值数组，可为 {@code null} 或长度不足 2
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> betweenIfPresent(SFunction<@NonNull T, ?> column, Object @Nullable [] values) {
        Object val1 = ArrayUtil.get(values, 0);
        Object val2 = ArrayUtil.get(values, 1);
        return betweenIfPresent(column, val1, val2);
    }

    /**
     * 拼接记录时间区间与查询时间闭区间的重叠条件。
     * <p>
     * 记录区间与查询区间重叠的条件为：记录开始值小于等于查询结束值，且记录结束值大于等于查询开始值。
     * 不能使用单字段 {@code BETWEEN} 代替，否则会漏掉完整覆盖查询区间的记录。
     *
     * @param beginColumn 记录开始值字段
     * @param endColumn   记录结束值字段
     * @param times       查询时间闭区间（下标 0 为开始时间、下标 1 为结束时间），可为 {@code null}
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> betweenIfPresent(
            SFunction<@NonNull T, ?> beginColumn, SFunction<@NonNull T, ?> endColumn, LocalDateTime @Nullable [] times) {
        return leIfPresent(beginColumn, ArrayUtil.get(times, 1))
                .geIfPresent(endColumn, ArrayUtil.get(times, 0));
    }

    // ========== 重写父类方法，方便链式调用 ==========

    /**
     * 指定查询单个字段。
     *
     * @param column 实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> select(SFunction<@NonNull T, ?> column) {
        super.select(true, Collections.singletonList(column));
        return this;
    }

    /**
     * 指定查询两个字段。
     *
     * @param col1 第一个实体字段引用
     * @param col2 第二个实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> select(SFunction<@NonNull T, ?> col1, SFunction<@NonNull T, ?> col2) {
        super.select(true, Arrays.asList(col1, col2));
        return this;
    }

    /**
     * 指定查询三个字段。
     *
     * @param col1 第一个实体字段引用
     * @param col2 第二个实体字段引用
     * @param col3 第三个实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    public LambdaQueryWrapperX<T> select(SFunction<@NonNull T, ?> col1, SFunction<@NonNull T, ?> col2, SFunction<@NonNull T, ?> col3) {
        super.select(true, Arrays.asList(col1, col2, col3));
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该查询列
     * @param columns   查询字段列表
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> select(boolean condition, List<SFunction<@NonNull T, ?>> columns) {
        super.select(condition, columns);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> eq(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.eq(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> eq(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.eq(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> ne(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.ne(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> ne(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.ne(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> gt(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.gt(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> gt(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.gt(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> ge(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.ge(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> ge(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.ge(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> lt(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.lt(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> lt(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.lt(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> le(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.le(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> le(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.le(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val1      区间下界
     * @param val2      区间上界
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> between(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val1, @Nullable Object val2) {
        super.between(condition, column, val1, val2);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val1   区间下界
     * @param val2   区间上界
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> between(SFunction<@NonNull T, ?> column, @Nullable Object val1, @Nullable Object val2) {
        super.between(column, val1, val2);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> like(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.like(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> like(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.like(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       右模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> likeRight(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.likeRight(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    右模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> likeRight(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.likeRight(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       左模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> likeLeft(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.likeLeft(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    左模糊匹配值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> likeLeft(SFunction<@NonNull T, ?> column, @Nullable Object val) {
        super.likeLeft(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param coll      候选值集合
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> in(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Collection<?> coll) {
        super.in(condition, column, coll);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param coll   候选值集合
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> in(SFunction<@NonNull T, ?> column, @Nullable Collection<?> coll) {
        super.in(column, coll);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param values    候选值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> in(boolean condition, SFunction<@NonNull T, ?> column, Object... values) {
        super.in(condition, column, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param values 候选值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> in(SFunction<@NonNull T, ?> column, Object... values) {
        super.in(column, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param coll      排除值集合
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> notIn(boolean condition, SFunction<@NonNull T, ?> column, @Nullable Collection<?> coll) {
        super.notIn(condition, column, coll);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param coll   排除值集合
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> notIn(SFunction<@NonNull T, ?> column, @Nullable Collection<?> coll) {
        super.notIn(column, coll);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param values    排除值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> notIn(boolean condition, SFunction<@NonNull T, ?> column, Object... values) {
        super.notIn(condition, column, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param values 排除值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> notIn(SFunction<@NonNull T, ?> column, Object... values) {
        super.notIn(column, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> isNull(boolean condition, SFunction<@NonNull T, ?> column) {
        super.isNull(condition, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> isNull(SFunction<@NonNull T, ?> column) {
        super.isNull(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> isNotNull(boolean condition, SFunction<@NonNull T, ?> column) {
        super.isNotNull(condition, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> isNotNull(SFunction<@NonNull T, ?> column) {
        super.isNotNull(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该排序条件
     * @param column    实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByAsc(boolean condition, SFunction<@NonNull T, ?> column) {
        super.orderByAsc(condition, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByAsc(SFunction<@NonNull T, ?> column) {
        super.orderByAsc(true, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该排序条件
     * @param columns   排序字段列表
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByAsc(boolean condition, List<SFunction<@NonNull T, ?>> columns) {
        super.orderByAsc(condition, columns);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param columns 排序字段列表
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByAsc(List<SFunction<@NonNull T, ?>> columns) {
        super.orderByAsc(true, columns);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该排序条件
     * @param column    实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByDesc(boolean condition, SFunction<@NonNull T, ?> column) {
        super.orderByDesc(condition, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByDesc(SFunction<@NonNull T, ?> column) {
        super.orderByDesc(true, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该排序条件
     * @param columns   排序字段列表
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByDesc(boolean condition, List<SFunction<@NonNull T, ?>> columns) {
        super.orderByDesc(condition, columns);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param columns 排序字段列表
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> orderByDesc(List<SFunction<@NonNull T, ?>> columns) {
        super.orderByDesc(true, columns);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该片段
     * @param lastSql   追加到 SQL 末尾的片段
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> last(boolean condition, String lastSql) {
        super.last(condition, lastSql);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param lastSql 追加到 SQL 末尾的片段
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> last(String lastSql) {
        super.last(lastSql);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该 SQL 片段
     * @param applySql  拼接的 SQL 片段
     * @param values    参数值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> apply(boolean condition, String applySql, Object... values) {
        super.apply(condition, applySql, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param applySql 拼接的 SQL 片段
     * @param values   参数值数组
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> apply(String applySql, Object... values) {
        super.apply(applySql, values);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> or() {
        super.or();
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public LambdaQueryWrapperX<T> or(boolean condition) {
        super.or(condition);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param consumer 嵌套条件构造回调
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> or(Consumer<LambdaQueryWrapper<@NonNull T>> consumer) {
        super.or(true, consumer);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param consumer  嵌套条件构造回调
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> or(boolean condition, Consumer<LambdaQueryWrapper<@NonNull T>> consumer) {
        super.or(condition, consumer);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param consumer 嵌套条件构造回调
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> and(Consumer<LambdaQueryWrapper<@NonNull T>> consumer) {
        super.and(true, consumer);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param consumer  嵌套条件构造回调
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public LambdaQueryWrapperX<T> and(boolean condition, Consumer<LambdaQueryWrapper<@NonNull T>> consumer) {
        super.and(condition, consumer);
        return this;
    }
}
