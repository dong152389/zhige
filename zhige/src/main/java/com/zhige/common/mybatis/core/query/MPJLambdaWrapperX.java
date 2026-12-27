package com.zhige.common.mybatis.core.query;

import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.github.yulichang.wrapper.MPJLambdaWrapper;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.util.Collection;
import java.util.function.Consumer;

/**
 * 拓展 MyBatis-Plus-Join {@link MPJLambdaWrapper} 的连表查询包装器。
 * <p>
 * 1. 增加 {@code xxxIfPresent} 系列方法：当入参为空（{@code null}、空白字符串或空集合）时自动跳过该条件；<br>
 * 2. 条件字段使用 {@code SFunction<S, ?>} + 方法级泛型 {@code <S>}：支持任意实体类字段（主表、子表、多表），
 * 由编译器自动推断字段所属实体类型；<br>
 * 3. 重写常用父类方法使链式调用保持返回当前扩展类型，并额外提供带扩展回调的 Join 写法。
 *
 * @param <T> 主表实体数据类型
 */
public class MPJLambdaWrapperX<T> extends MPJLambdaWrapper<T> {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 当模糊匹配值不为空白字符串时追加两侧模糊条件 {@code column LIKE %val%}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> likeIfPresent(SFunction<@NonNull S, ?> column, @Nullable String val) {
        if (StringUtils.hasText(val)) {
            return (MPJLambdaWrapperX<T>) super.like(column, val);
        }
        return this;
    }

    /**
     * 当模糊匹配值不为空白字符串时追加右模糊条件 {@code column LIKE val%}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> likeRightIfPresent(SFunction<@NonNull S, ?> column, @Nullable String val) {
        if (StringUtils.hasText(val)) {
            return (MPJLambdaWrapperX<T>) super.likeRight(column, val);
        }
        return this;
    }

    /**
     * 当候选值集合非空时追加 {@code IN} 条件。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param values 候选值集合，为 {@code null} 或空集合时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> inIfPresent(SFunction<@NonNull S, ?> column, @Nullable Collection<?> values) {
        if (ObjectUtil.isAllNotEmpty(values) && !ArrayUtil.isEmpty(values)) {
            return (MPJLambdaWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当候选值数组非空时追加 {@code IN} 条件。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param values 候选值数组，为 {@code null} 或空数组时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> inIfPresent(SFunction<@NonNull S, ?> column, Object @Nullable ... values) {
        if (ObjectUtil.isAllNotEmpty(values) && !ArrayUtil.isEmpty(values)) {
            return (MPJLambdaWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加等值条件 {@code column = val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为空（{@code null}、空字符串、空集合等）时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> eqIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (ObjectUtil.isNotEmpty(val)) {
            return (MPJLambdaWrapperX<T>) super.eq(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加不等条件 {@code column <> val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为空时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> neIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (ObjectUtil.isNotEmpty(val)) {
            return (MPJLambdaWrapperX<T>) super.ne(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加大于条件 {@code column > val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> gtIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (val != null) {
            return (MPJLambdaWrapperX<T>) super.gt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加大于等于条件 {@code column >= val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> geIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (val != null) {
            return (MPJLambdaWrapperX<T>) super.ge(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加小于条件 {@code column < val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> ltIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (val != null) {
            return (MPJLambdaWrapperX<T>) super.lt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为 {@code null} 时追加小于等于条件 {@code column <= val}。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> leIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val) {
        if (val != null) {
            return (MPJLambdaWrapperX<T>) super.le(column, val);
        }
        return this;
    }

    /**
     * 从区间值数组 {@code values[0]}、{@code values[1]} 中读取上下界并拼装范围条件。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param values 区间值数组，可为 {@code null} 或长度不足 2
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> betweenIfPresent(SFunction<@NonNull S, ?> column, Object @Nullable [] values) {
        Object val1 = ArrayUtil.get(values, 0);
        Object val2 = ArrayUtil.get(values, 1);
        return betweenIfPresent(column, val1, val2);
    }

    /**
     * 根据区间上下界拼装范围条件。
     * <p>
     * 上下界均存在时生成闭区间 {@code BETWEEN}；仅下界存在时退化为 {@code >=}；仅上界存在时退化为 {@code <=}；
     * 两者均不存在时跳过该条件。
     *
     * @param column 实体字段引用（支持任意表实体）
     * @param val1   区间下界，可为 {@code null}
     * @param val2   区间上界，可为 {@code null}
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <S> MPJLambdaWrapperX<T> betweenIfPresent(SFunction<@NonNull S, ?> column, @Nullable Object val1, @Nullable Object val2) {
        if (val1 != null && val2 != null) {
            return (MPJLambdaWrapperX<T>) super.between(column, val1, val2);
        }
        if (val1 != null) {
            return (MPJLambdaWrapperX<T>) super.ge(column, val1);
        }
        if (val2 != null) {
            return (MPJLambdaWrapperX<T>) super.le(column, val2);
        }
        return this;
    }

    // ========== 重写父类方法，方便链式调用 ==========

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    实体字段引用
     * @param val       比较值
     * @param <X>       字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> eq(boolean condition, SFunction<@NonNull X, ?> column, @Nullable Object val) {
        super.eq(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param val    比较值
     * @param <X>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> eq(SFunction<@NonNull X, ?> column, @Nullable Object val) {
        super.eq(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <X>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> orderByDesc(SFunction<@NonNull X, ?> column) {
        super.orderByDesc(true, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <X>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> orderByAsc(SFunction<@NonNull X, ?> column) {
        super.orderByAsc(true, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param lastSql 追加到 SQL 末尾的片段
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public MPJLambdaWrapperX<T> last(String lastSql) {
        super.last(lastSql);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param coll   候选值集合
     * @param <X>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> in(SFunction<@NonNull X, ?> column, @Nullable Collection<?> coll) {
        super.in(column, coll);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz 待查询全部字段的实体类
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public MPJLambdaWrapperX<T> selectAll(Class<?> clazz) {
        super.selectAll(clazz);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz  待查询全部字段的实体类
     * @param prefix 表别名前缀
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public MPJLambdaWrapperX<T> selectAll(Class<?> clazz, String prefix) {
        super.selectAll(clazz, prefix);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectAs(SFunction<@NonNull S, ?> column, String alias) {
        super.selectAs(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名
     * @param alias  结果字段别名（实体字段引用）
     * @param <E>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <E> MPJLambdaWrapperX<T> selectAs(String column, SFunction<@NonNull E, ?> alias) {
        super.selectAs(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectAs(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectAs(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param index  表别名索引
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <E>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <E, X> MPJLambdaWrapperX<T> selectAs(String index, SFunction<@NonNull E, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectAs(index, column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param source 源实体类
     * @param tag    目标实体类
     * @param <E>    目标实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public <E> MPJLambdaWrapperX<T> selectAsClass(Class<E> source, Class<?> tag) {
        super.selectAsClass(source, tag);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz    子查询实体类
     * @param consumer 子查询包装器构造回调
     * @param alias    结果字段别名（实体字段引用）
     * @param <E>      子查询实体类型
     * @param <F>      别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <E, F> MPJLambdaWrapperX<T> selectSub(Class<E> clazz, Consumer<MPJLambdaWrapper<E>> consumer, SFunction<@NonNull F, ?> alias) {
        super.selectSub(clazz, consumer, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz    子查询实体类
     * @param st       子查询 SQL 片段
     * @param consumer 子查询包装器构造回调
     * @param alias    结果字段别名（实体字段引用）
     * @param <E>      子查询实体类型
     * @param <F>      别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <E, F> MPJLambdaWrapperX<T> selectSub(Class<E> clazz, String st, Consumer<MPJLambdaWrapper<E>> consumer, SFunction<@NonNull F, ?> alias) {
        super.selectSub(clazz, st, consumer, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectCount(SFunction<@NonNull S, ?> column) {
        super.selectCount(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名或实体字段引用
     * @param alias  结果字段别名
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public MPJLambdaWrapperX<T> selectCount(Object column, String alias) {
        super.selectCount(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名或实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <X> MPJLambdaWrapperX<T> selectCount(Object column, SFunction<@NonNull X, ?> alias) {
        super.selectCount(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectCount(SFunction<@NonNull S, ?> column, String alias) {
        super.selectCount(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectCount(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectCount(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectSum(SFunction<@NonNull S, ?> column) {
        super.selectSum(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectSum(SFunction<@NonNull S, ?> column, String alias) {
        super.selectSum(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectSum(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectSum(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectMax(SFunction<@NonNull S, ?> column) {
        super.selectMax(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectMax(SFunction<@NonNull S, ?> column, String alias) {
        super.selectMax(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectMax(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectMax(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectMin(SFunction<@NonNull S, ?> column) {
        super.selectMin(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectMin(SFunction<@NonNull S, ?> column, String alias) {
        super.selectMin(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectMin(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectMin(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectAvg(SFunction<@NonNull S, ?> column) {
        super.selectAvg(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectAvg(SFunction<@NonNull S, ?> column, String alias) {
        super.selectAvg(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectAvg(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectAvg(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectLen(SFunction<@NonNull S, ?> column) {
        super.selectLen(column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名
     * @param <S>    字段所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S> MPJLambdaWrapperX<T> selectLen(SFunction<@NonNull S, ?> column, String alias) {
        super.selectLen(column, alias);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 实体字段引用
     * @param alias  结果字段别名（实体字段引用）
     * @param <S>    字段所属实体类型
     * @param <X>    别名所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <S, X> MPJLambdaWrapperX<T> selectLen(SFunction<@NonNull S, ?> column, SFunction<@NonNull X, ?> alias) {
        super.selectLen(column, alias);
        return this;
    }

    // ========== 关键重写：使 leftJoin / rightJoin / innerJoin 返回当前扩展类型 ==========

    /**
     * {@inheritDoc}
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <A, B> MPJLambdaWrapperX<T> leftJoin(Class<A> clazz, SFunction<@NonNull A, ?> left, SFunction<@NonNull B, ?> right) {
        super.leftJoin(clazz, left, right);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <A, B> MPJLambdaWrapperX<T> rightJoin(Class<A> clazz, SFunction<@NonNull A, ?> left, SFunction<@NonNull B, ?> right) {
        super.rightJoin(clazz, left, right);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    @SuppressWarnings("null") // 桥接第三方 Wrapper 未标注空注解的父签名，收紧 SFunction 接收者为 @NonNull
    public <A, B> MPJLambdaWrapperX<T> innerJoin(Class<A> clazz, SFunction<@NonNull A, ?> left, SFunction<@NonNull B, ?> right) {
        super.innerJoin(clazz, left, right);
        return this;
    }

    // ========== 添加扩展 Join 支持：在关联条件后追加自定义回调 ==========

    /**
     * 追加左连接，并在连接完成后执行扩展回调（通常用于补充 ON 条件）。
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param ext   扩展回调，参数为当前包装器自身；为 {@code null} 时不执行
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <A, B> MPJLambdaWrapperX<T> leftJoin(Class<A> clazz, SFunction<@NonNull A, ?> left,
                                                 SFunction<@NonNull B, ?> right, @Nullable Consumer<MPJLambdaWrapperX<T>> ext) {
        super.leftJoin(clazz, left, right);
        if (ext != null) {
            ext.accept(this);
        }
        return this;
    }

    /**
     * 追加右连接，并在连接完成后执行扩展回调（通常用于补充 ON 条件）。
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param ext   扩展回调，参数为当前包装器自身；为 {@code null} 时不执行
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <A, B> MPJLambdaWrapperX<T> rightJoin(Class<A> clazz, SFunction<@NonNull A, ?> left,
                                                  SFunction<@NonNull B, ?> right, @Nullable Consumer<MPJLambdaWrapperX<T>> ext) {
        super.rightJoin(clazz, left, right);
        if (ext != null) {
            ext.accept(this);
        }
        return this;
    }

    /**
     * 追加内连接，并在连接完成后执行扩展回调（通常用于补充 ON 条件）。
     *
     * @param clazz 关联实体类
     * @param left  左表关联字段
     * @param right 关联表关联字段
     * @param ext   扩展回调，参数为当前包装器自身；为 {@code null} 时不执行
     * @param <A>   关联实体类型
     * @param <B>   关联表所属实体类型
     * @return 当前包装器自身，便于链式调用
     */
    public <A, B> MPJLambdaWrapperX<T> innerJoin(Class<A> clazz, SFunction<@NonNull A, ?> left,
                                                  SFunction<@NonNull B, ?> right, @Nullable Consumer<MPJLambdaWrapperX<T>> ext) {
        super.innerJoin(clazz, left, right);
        if (ext != null) {
            ext.accept(this);
        }
        return this;
    }
}
