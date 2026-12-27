package com.zhige.common.mybatis.core.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.toolkit.Db;
import com.github.yulichang.base.MPJBaseMapper;
import com.github.yulichang.interfaces.MPJBaseJoin;
import com.github.yulichang.wrapper.MPJLambdaWrapper;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.common.mybatis.core.util.JdbcUtils;
import com.zhige.common.mybatis.core.util.MyBatisUtils;
import com.zhige.common.pojo.PageParam;
import com.zhige.common.pojo.PageResult;
import com.zhige.common.pojo.SortablePageParam;
import com.zhige.common.pojo.SortingField;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;

/**
 * 在 MyBatis-Plus 的 {@link com.baomidou.mybatisplus.core.mapper.BaseMapper} 基础上拓展的通用 Mapper 接口，提供更多便捷能力：
 * <ol>
 *     <li>{@code BaseMapper}：MyBatis-Plus 基础接口，提供标准 CRUD 能力；</li>
 *     <li>{@link MPJBaseMapper}：MyBatis-Plus-Join 基础接口，提供连表 Join 查询能力；</li>
 *     <li>本接口补充了分页/排序查询、字段条件快捷查询、悲观锁查询、批量写入与批量删除等常用方法。</li>
 * </ol>
 *
 * @param <T> 数据库实体类型
 */
public interface BaseMapperX<T> extends MPJBaseMapper<T> {

    /**
     * 根据带排序字段的分页参数执行分页查询。
     *
     * @param pageParam    分页与排序参数
     * @param queryWrapper 查询条件包装器
     * @return 分页查询结果
     */
    default PageResult<T> selectPage(SortablePageParam pageParam, @Param("ew") Wrapper<T> queryWrapper) {
        return selectPage(pageParam, pageParam.getSortingFields(), queryWrapper);
    }

    /**
     * 根据分页参数执行分页查询。
     *
     * @param pageParam    分页参数
     * @param queryWrapper 查询条件包装器
     * @return 分页查询结果
     */
    default PageResult<T> selectPage(PageParam pageParam, @Param("ew") Wrapper<T> queryWrapper) {
        return selectPage(pageParam, null, queryWrapper);
    }

    /**
     * 根据分页参数与排序字段执行分页查询。
     * <p>
     * 当每页条数为 {@link PageParam#PAGE_SIZE_NONE} 时不分页，直接查询全部满足条件的数据。
     *
     * @param pageParam     分页参数
     * @param sortingFields 排序字段集合，可为 {@code null}
     * @param queryWrapper  查询条件包装器
     * @return 分页查询结果
     */
    default PageResult<T> selectPage(PageParam pageParam, @Nullable Collection<SortingField> sortingFields,
                                     @Param("ew") Wrapper<T> queryWrapper) {
        // 特殊：不分页，直接查询全部
        if (PageParam.PAGE_SIZE_NONE.equals(pageParam.getPageSize())) {
            MyBatisUtils.addOrder(queryWrapper, sortingFields);
            List<T> list = selectList(queryWrapper);
            return new PageResult<>(list, (long) list.size());
        }

        // MyBatis-Plus 分页查询
        IPage<T> mpPage = MyBatisUtils.buildPage(pageParam, sortingFields);
        selectPage(mpPage, queryWrapper);
        // 转换为统一分页结果
        return new PageResult<>(mpPage.getRecords(), mpPage.getTotal());
    }

    /**
     * 执行连表分页查询并返回指定结果类型。
     * <p>
     * 当每页条数为 {@link PageParam#PAGE_SIZE_NONE} 时不分页，直接查询全部满足条件的数据。
     *
     * @param pageParam     分页参数
     * @param clazz         结果集类型
     * @param lambdaWrapper MyBatis-Plus-Join 查询条件包装器
     * @param <D>           结果集泛型类型
     * @return 分页查询结果
     */
    default <D> PageResult<D> selectJoinPage(PageParam pageParam, Class<D> clazz, MPJLambdaWrapper<T> lambdaWrapper) {
        // 特殊：不分页，直接查询全部
        if (PageParam.PAGE_SIZE_NONE.equals(pageParam.getPageSize())) {
            List<D> list = selectJoinList(clazz, lambdaWrapper);
            return new PageResult<>(list, (long) list.size());
        }

        // MyBatis-Plus-Join 分页查询
        IPage<D> mpPage = MyBatisUtils.buildPage(pageParam);
        selectJoinPage(mpPage, clazz, lambdaWrapper);
        // 转换为统一分页结果
        return new PageResult<>(mpPage.getRecords(), mpPage.getTotal());
    }

    /**
     * 执行带排序字段的连表分页查询并返回指定结果类型。
     * <p>
     * 当每页条数为 {@link PageParam#PAGE_SIZE_NONE} 时不分页，直接查询全部满足条件的数据。
     *
     * @param pageParam     带排序字段的分页参数
     * @param clazz         结果集类型
     * @param lambdaWrapper MyBatis-Plus-Join 查询条件包装器
     * @param <D>           结果集泛型类型
     * @return 分页查询结果
     */
    default <D> PageResult<D> selectJoinPage(SortablePageParam pageParam, Class<D> clazz, MPJLambdaWrapper<T> lambdaWrapper) {
        // 特殊：不分页，直接查询全部
        if (PageParam.PAGE_SIZE_NONE.equals(pageParam.getPageSize())) {
            List<D> list = selectJoinList(clazz, lambdaWrapper);
            return new PageResult<>(list, (long) list.size());
        }

        // MyBatis-Plus-Join 分页查询
        IPage<D> mpPage = MyBatisUtils.buildPage(pageParam, pageParam.getSortingFields());
        selectJoinPage(mpPage, clazz, lambdaWrapper);
        // 转换为统一分页结果
        return new PageResult<>(mpPage.getRecords(), mpPage.getTotal());
    }

    /**
     * 使用通用连表查询包装器执行分页查询并返回指定结果类型。
     *
     * @param pageParam        分页参数
     * @param resultTypeClass  结果集类型
     * @param joinQueryWrapper MyBatis-Plus-Join 通用连表查询包装器
     * @param <DTO>            结果集泛型类型
     * @return 分页查询结果
     */
    default <DTO> PageResult<DTO> selectJoinPage(PageParam pageParam, Class<DTO> resultTypeClass, MPJBaseJoin<T> joinQueryWrapper) {
        IPage<DTO> mpPage = MyBatisUtils.buildPage(pageParam);
        selectJoinPage(mpPage, resultTypeClass, joinQueryWrapper);
        // 转换为统一分页结果
        return new PageResult<>(mpPage.getRecords(), mpPage.getTotal());
    }

    /**
     * 根据字符串字段名与字段值查询单条记录。
     *
     * @param field 数据库列名
     * @param value 字段值，可为 {@code null}
     * @return 匹配的实体；不存在或匹配多条时由 MyBatis-Plus 行为决定
     */
    default T selectOne(String field, @Nullable Object value) {
        return selectOne(new QueryWrapper<T>().eq(field, value));
    }

    /**
     * 根据 Lambda 字段引用与字段值查询单条记录。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOne(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        return selectOne(new LambdaQueryWrapperX<T>().eq(field, value));
    }

    /**
     * 根据两个字符串字段名与字段值查询单条记录。
     *
     * @param field1 第一个数据库列名
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个数据库列名
     * @param value2 第二个字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOne(String field1, @Nullable Object value1, String field2, @Nullable Object value2) {
        return selectOne(new QueryWrapper<T>().eq(field1, value1).eq(field2, value2));
    }

    /**
     * 根据两个 Lambda 字段引用与字段值查询单条记录。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOne(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                        SFunction<@NonNull T, ?> field2, @Nullable Object value2) {
        return selectOne(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2));
    }

    /**
     * 根据三个 Lambda 字段引用与字段值查询单条记录。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @param field3 第三个实体字段引用
     * @param value3 第三个字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOne(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                        SFunction<@NonNull T, ?> field2, @Nullable Object value2,
                        SFunction<@NonNull T, ?> field3, @Nullable Object value3) {
        return selectOne(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2).eq(field3, value3));
    }

    /**
     * 获得满足条件的一条记录，并使用 {@code FOR UPDATE} 锁定。
     * <p>
     * 注意：需要在事务中调用，否则锁会立即释放。
     *
     * @param queryWrapper 查询条件包装器
     * @return 匹配的实体
     */
    default T selectOneForUpdate(LambdaQueryWrapper<T> queryWrapper) {
        return selectOne(queryWrapper.last("FOR UPDATE"));
    }

    /**
     * 根据 Lambda 字段引用与字段值获得一条记录，并使用 {@code FOR UPDATE} 锁定。
     * <p>
     * 注意：需要在事务中调用，否则锁会立即释放。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOneForUpdate(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        return selectOneForUpdate(new LambdaQueryWrapperX<T>().eq(field, value));
    }

    /**
     * 根据两个 Lambda 字段引用与字段值获得一条记录，并使用 {@code FOR UPDATE} 锁定。
     * <p>
     * 注意：需要在事务中调用，否则锁会立即释放。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOneForUpdate(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                                 SFunction<@NonNull T, ?> field2, @Nullable Object value2) {
        return selectOneForUpdate(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2));
    }

    /**
     * 根据三个 Lambda 字段引用与字段值获得一条记录，并使用 {@code FOR UPDATE} 锁定。
     * <p>
     * 注意：需要在事务中调用，否则锁会立即释放。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @param field3 第三个实体字段引用
     * @param value3 第三个字段值，可为 {@code null}
     * @return 匹配的实体
     */
    default T selectOneForUpdate(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                                 SFunction<@NonNull T, ?> field2, @Nullable Object value2,
                                 SFunction<@NonNull T, ?> field3, @Nullable Object value3) {
        return selectOneForUpdate(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2).eq(field3, value3));
    }

    /**
     * 获得满足条件的第 1 条记录，并使用 {@code FOR UPDATE} 锁定。
     * <p>
     * 注意：需要在事务中调用，否则锁会立即释放。
     *
     * @param queryWrapper 查询条件包装器
     * @return 匹配的第一条实体
     */
    default T selectFirstOneForUpdate(LambdaQueryWrapper<T> queryWrapper) {
        return selectOne(queryWrapper.last("LIMIT 1 FOR UPDATE"));
    }

    /**
     * 根据 Lambda 字段引用与字段值获取满足条件的第 1 条记录。
     * <p>
     * 用于解决并发场景下存在多条记录时使用 {@code selectOne} 会抛出异常的问题。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 第一条匹配记录；不存在时返回 {@code null}
     */
    default T selectFirstOne(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        List<T> list = selectList(new LambdaQueryWrapperX<T>().eq(field, value));
        return CollUtil.getFirst(list);
    }

    /**
     * 根据两个 Lambda 字段引用与字段值获取满足条件的第 1 条记录。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @return 第一条匹配记录；不存在时返回 {@code null}
     */
    default T selectFirstOne(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                             SFunction<@NonNull T, ?> field2, @Nullable Object value2) {
        List<T> list = selectList(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2));
        return CollUtil.getFirst(list);
    }

    /**
     * 根据三个 Lambda 字段引用与字段值获取满足条件的第 1 条记录。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @param field3 第三个实体字段引用
     * @param value3 第三个字段值，可为 {@code null}
     * @return 第一条匹配记录；不存在时返回 {@code null}
     */
    default T selectFirstOne(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                             SFunction<@NonNull T, ?> field2, @Nullable Object value2,
                             SFunction<@NonNull T, ?> field3, @Nullable Object value3) {
        List<T> list = selectList(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2).eq(field3, value3));
        return CollUtil.getFirst(list);
    }

    /**
     * 获取满足条件的最后一条记录（按查询返回顺序取末条）。
     *
     * @param queryWrapper 查询条件包装器
     * @return 最后一条记录；不存在时返回 {@code null}
     */
    default T selectLastOne(LambdaQueryWrapper<T> queryWrapper) {
        return CollUtil.getLast(selectList(queryWrapper));
    }

    /**
     * 统计当前表的全部记录数。
     *
     * @return 总记录数
     */
    default Long selectCount() {
        return selectCount(new QueryWrapper<>());
    }

    /**
     * 根据字符串字段名与字段值统计记录数。
     *
     * @param field 数据库列名
     * @param value 字段值，可为 {@code null}
     * @return 满足条件的记录数
     */
    default Long selectCount(String field, @Nullable Object value) {
        return selectCount(new QueryWrapper<T>().eq(field, value));
    }

    /**
     * 根据 Lambda 字段引用与字段值统计记录数。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 满足条件的记录数
     */
    default Long selectCount(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        return selectCount(new LambdaQueryWrapperX<T>().eq(field, value));
    }

    /**
     * 查询当前表的全部记录。
     *
     * @return 全部记录列表
     */
    default List<T> selectList() {
        return selectList(new QueryWrapper<>());
    }

    /**
     * 根据字符串字段名与字段值查询记录列表。
     *
     * @param field 数据库列名
     * @param value 字段值，可为 {@code null}
     * @return 满足条件的记录列表
     */
    default List<T> selectList(String field, @Nullable Object value) {
        return selectList(new QueryWrapper<T>().eq(field, value));
    }

    /**
     * 根据 Lambda 字段引用与字段值查询记录列表。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 满足条件的记录列表
     */
    default List<T> selectList(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        return selectList(new LambdaQueryWrapperX<T>().eq(field, value));
    }

    /**
     * 根据字符串字段名与候选值集合执行 {@code IN} 查询。
     *
     * @param field  数据库列名
     * @param values 候选值集合，为空时直接返回空列表
     * @return 满足条件的记录列表
     */
    default List<T> selectList(String field, @Nullable Collection<?> values) {
        if (CollUtil.isEmpty(values)) {
            return CollUtil.newArrayList();
        }
        return selectList(new QueryWrapper<T>().in(field, values));
    }

    /**
     * 根据 Lambda 字段引用与候选值集合执行 {@code IN} 查询。
     *
     * @param field  实体字段引用
     * @param values 候选值集合，为空时直接返回空列表
     * @return 满足条件的记录列表
     */
    default List<T> selectList(SFunction<@NonNull T, ?> field, @Nullable Collection<?> values) {
        if (CollUtil.isEmpty(values)) {
            return CollUtil.newArrayList();
        }
        return selectList(new LambdaQueryWrapperX<T>().in(field, values));
    }

    /**
     * 根据两个 Lambda 字段引用与字段值查询记录列表。
     *
     * @param field1 第一个实体字段引用
     * @param value1 第一个字段值，可为 {@code null}
     * @param field2 第二个实体字段引用
     * @param value2 第二个字段值，可为 {@code null}
     * @return 满足条件的记录列表
     */
    default List<T> selectList(SFunction<@NonNull T, ?> field1, @Nullable Object value1,
                               SFunction<@NonNull T, ?> field2, @Nullable Object value2) {
        return selectList(new LambdaQueryWrapperX<T>().eq(field1, value1).eq(field2, value2));
    }

    /**
     * 批量插入数据，适合大量数据写入场景。
     * <p>
     * SQL Server 下批量插入后无法回填主键，因此退化为逐条插入；其余数据库使用 MyBatis-Plus 批量保存。
     *
     * @param entities 待插入实体集合
     * @return 是否插入成功；实体集合为空时返回 {@code false}
     */
    default Boolean insertBatch(Collection<T> entities) {
        DbType dbType = JdbcUtils.getDbType();
        if (JdbcUtils.isSQLServer(dbType)) {
            entities.forEach(this::insert);
            return CollUtil.isNotEmpty(entities);
        }
        return Db.saveBatch(entities);
    }

    /**
     * 按指定分批大小批量插入数据，适合大量数据写入场景。
     * <p>
     * SQL Server 下批量插入后无法回填主键，因此退化为逐条插入；其余数据库使用 MyBatis-Plus 批量保存。
     *
     * @param entities 待插入实体集合
     * @param size     每批提交数量，{@link Db#saveBatch(Collection, int)} 默认为 1000
     * @return 是否插入成功；实体集合为空时返回 {@code false}
     */
    default Boolean insertBatch(Collection<T> entities, int size) {
        DbType dbType = JdbcUtils.getDbType();
        if (JdbcUtils.isSQLServer(dbType)) {
            entities.forEach(this::insert);
            return CollUtil.isNotEmpty(entities);
        }
        return Db.saveBatch(entities, size);
    }

    /**
     * 使用给定实体对象更新全表所有记录（不推荐在大表上使用）。
     *
     * @param update 更新实体对象，非空字段将被写入
     * @return 受影响的行数
     */
    default int updateBatch(T update) {
        return update(update, new QueryWrapper<>());
    }

    /**
     * 根据主键批量更新实体集合。
     *
     * @param entities 待更新实体集合
     * @return 是否更新成功
     */
    default Boolean updateBatch(Collection<T> entities) {
        return Db.updateBatchById(entities);
    }

    /**
     * 根据主键按指定分批大小批量更新实体集合。
     *
     * @param entities 待更新实体集合
     * @param size     每批提交数量
     * @return 是否更新成功
     */
    default Boolean updateBatch(Collection<T> entities, int size) {
        return Db.updateBatchById(entities, size);
    }

    /**
     * 根据字符串字段名与字段值删除记录。
     *
     * @param field 数据库列名
     * @param value 字段值
     * @return 受影响的行数
     */
    default int delete(String field, String value) {
        return delete(new QueryWrapper<T>().eq(field, value));
    }

    /**
     * 根据 Lambda 字段引用与字段值删除记录。
     *
     * @param field 实体字段引用
     * @param value 字段值，可为 {@code null}
     * @return 受影响的行数
     */
    default int delete(SFunction<@NonNull T, ?> field, @Nullable Object value) {
        return delete(new LambdaQueryWrapperX<T>().eq(field, value));
    }

    /**
     * 根据 Lambda 字段引用与候选值集合批量删除记录。
     *
     * @param field  实体字段引用
     * @param values 候选值集合，为空时不执行删除并返回 {@code 0}
     * @return 受影响的行数
     */
    default int deleteBatch(SFunction<@NonNull T, ?> field, @Nullable Collection<?> values) {
        if (CollUtil.isEmpty(values)) {
            return 0;
        }
        return delete(new LambdaQueryWrapperX<T>().in(field, values));
    }
}
