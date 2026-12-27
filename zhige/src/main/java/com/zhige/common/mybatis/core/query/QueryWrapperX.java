package com.zhige.common.mybatis.core.query;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ArrayUtil;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhige.common.mybatis.core.util.JdbcUtils;
import org.springframework.util.StringUtils;

import java.io.Serial;
import java.util.Collection;

/**
 * 拓展 MyBatis-Plus {@link QueryWrapper} 的字符串列查询包装器。
 * <p>
 * 在原生能力基础上增加 {@code xxxIfPresent} 系列方法：当入参为空（{@code null}、空白字符串或空集合）时自动跳过该条件，
 * 从而简化动态查询条件的拼装；同时重写常用父类方法使链式调用保持返回当前扩展类型。
 *
 * @param <T> 实体数据类型
 */
public class QueryWrapperX<T> extends QueryWrapper<T> {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 当模糊匹配值不为空白字符串时追加两侧模糊条件 {@code column LIKE %val%}。
     *
     * @param column 数据库列名
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> likeIfPresent(String column, String val) {
        if (StringUtils.hasText(val)) {
            return (QueryWrapperX<T>) super.like(column, val);
        }
        return this;
    }

    /**
     * 当模糊匹配值不为空白字符串时追加右模糊条件 {@code column LIKE val%}。
     *
     * @param column 数据库列名
     * @param val    模糊匹配值，为 {@code null} 或空白字符串时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> likeRightIfPresent(String column, String val) {
        if (StringUtils.hasText(val)) {
            return (QueryWrapperX<T>) super.likeRight(column, val);
        }
        return this;
    }

    /**
     * 当候选值集合非空时追加 {@code IN} 条件。
     *
     * @param column 数据库列名
     * @param values 候选值集合，为 {@code null} 或空集合时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> inIfPresent(String column, Collection<?> values) {
        if (CollUtil.isNotEmpty(values)) {
            return (QueryWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当候选值数组非空时追加 {@code IN} 条件。
     *
     * @param column 数据库列名
     * @param values 候选值数组，为 {@code null} 或空数组时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> inIfPresent(String column, Object... values) {
        if (ArrayUtil.isNotEmpty(values)) {
            return (QueryWrapperX<T>) super.in(column, values);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加等值条件 {@code column = val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为空（{@code null}、空字符串、空集合等）时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> eqIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.eq(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加不等条件 {@code column <> val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为空时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> neIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.ne(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加大于条件 {@code column > val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> gtIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.gt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加大于等于条件 {@code column >= val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> geIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.ge(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加小于条件 {@code column < val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> ltIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.lt(column, val);
        }
        return this;
    }

    /**
     * 当字段值不为空时追加小于等于条件 {@code column <= val}。
     *
     * @param column 数据库列名
     * @param val    比较值，为 {@code null} 时跳过该条件
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> leIfPresent(String column, Object val) {
        if (val != null) {
            return (QueryWrapperX<T>) super.le(column, val);
        }
        return this;
    }

    /**
     * 根据区间上下界拼装范围条件。
     * <p>
     * 上下界均存在时生成闭区间 {@code BETWEEN}；仅下界存在时退化为 {@code >=}；仅上界存在时退化为 {@code <=}；
     * 两者均不存在时跳过该条件。
     *
     * @param column 数据库列名
     * @param val1   区间下界，可为 {@code null}
     * @param val2   区间上界，可为 {@code null}
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> betweenIfPresent(String column, Object val1, Object val2) {
        if (val1 != null && val2 != null) {
            return (QueryWrapperX<T>) super.between(column, val1, val2);
        }
        if (val1 != null) {
            return (QueryWrapperX<T>) super.ge(column, val1);
        }
        if (val2 != null) {
            return (QueryWrapperX<T>) super.le(column, val2);
        }
        return this;
    }

    /**
     * 从区间值数组 {@code values[0]}、{@code values[1]} 中读取上下界并拼装范围条件。
     *
     * @param column 数据库列名
     * @param values 区间值数组，可为 {@code null} 或长度不足 2
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> betweenIfPresent(String column, Object[] values) {
        Object val1 = ArrayUtil.get(values, 0);
        Object val2 = ArrayUtil.get(values, 1);
        return betweenIfPresent(column, val1, val2);
    }

    // ========== 重写父类方法，方便链式调用 ==========

    /**
     * {@inheritDoc}
     *
     * @param condition 是否拼接该条件
     * @param column    数据库列名
     * @param val       比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public QueryWrapperX<T> eq(boolean condition, String column, Object val) {
        super.eq(condition, column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名
     * @param val    比较值
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public QueryWrapperX<T> eq(String column, Object val) {
        super.eq(column, val);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public QueryWrapperX<T> orderByDesc(String column) {
        super.orderByDesc(true, column);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param lastSql 追加到 SQL 末尾的片段
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public QueryWrapperX<T> last(String lastSql) {
        super.last(lastSql);
        return this;
    }

    /**
     * {@inheritDoc}
     *
     * @param column 数据库列名
     * @param coll   候选值集合
     * @return 当前包装器自身，便于链式调用
     */
    @Override
    public QueryWrapperX<T> in(String column, Collection<?> coll) {
        super.in(column, coll);
        return this;
    }

    /**
     * 限制查询返回的记录条数（取前 {@code n} 条）。
     * <p>
     * 不同数据库采用不同语法实现：Oracle 使用 {@code ROWNUM <= n}，SQL Server 使用 {@code SELECT TOP n *}，
     * 其余数据库（MySQL、PostgreSQL、达梦、人大金仓等）使用 {@code LIMIT n}。
     * 注意：多数据源且数据库类型不一致时需留意各语法的兼容性。
     *
     * @param n 限制返回的最大记录条数
     * @return 当前包装器自身，便于链式调用
     */
    public QueryWrapperX<T> limitN(int n) {
        DbType dbType = JdbcUtils.getDbType();
        switch (dbType) {
            case ORACLE:
            case ORACLE_12C:
                super.le("ROWNUM", n);
                break;
            case SQL_SERVER:
            case SQL_SERVER2005:
                // SQL Server 通过 SELECT TOP n * 实现条数限制，因此使用 * 查询剩余字段
                super.select("TOP " + n + " *");
                break;
            default:
                // MySQL、PostgreSQL、DM 达梦、KingbaseES 人大金仓均采用 LIMIT 实现
                super.last("LIMIT " + n);
                break;
        }
        return this;
    }
}
