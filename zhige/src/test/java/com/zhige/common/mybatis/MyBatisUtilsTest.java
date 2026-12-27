package com.zhige.common.mybatis;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.common.mybatis.core.util.MyBatisUtils;
import com.zhige.common.pojo.PageParam;
import com.zhige.common.pojo.SortablePageParam;
import com.zhige.common.pojo.SortingField;
import com.zhige.module.user.entity.SysUser;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link MyBatisUtils} 与分页参数 POJO 的单元测试。
 */
class MyBatisUtilsTest {

    @BeforeAll
    static void initTableInfo() {
        MyBatisTestSupport.initTableInfo(SysUser.class);
    }

    @Test
    void pageParamUsesDefaultPageNoAndSizeAndSupportsNoPagingFlag() {
        PageParam param = new PageParam();
        assertThat(param.getPageNo()).isEqualTo(1);
        assertThat(param.getPageSize()).isEqualTo(10);
        assertThat(PageParam.PAGE_SIZE_NONE).isEqualTo(-1);

        SortablePageParam sortable = new SortablePageParam();
        sortable.setPageNo(null);
        sortable.setPageSize(null);
        assertThat(sortable.getPageNo()).isEqualTo(1);
        assertThat(sortable.getPageSize()).isEqualTo(10);
    }

    @Test
    void buildPageConvertsCamelCaseSortingFieldsToUnderlineColumns() {
        PageParam param = new PageParam();
        param.setPageNo(2);
        param.setPageSize(15);

        Page<SysUser> page = MyBatisUtils.buildPage(param, List.of(
                new SortingField("createdAt", "desc"),
                new SortingField("id", "asc")
        ));

        assertThat(page.getCurrent()).isEqualTo(2);
        assertThat(page.getSize()).isEqualTo(15);
        assertThat(page.orders()).hasSize(2);
        assertThat(page.orders().get(0).getColumn()).isEqualTo("created_at");
        assertThat(page.orders().get(0).isAsc()).isFalse();
        assertThat(page.orders().get(1).getColumn()).isEqualTo("id");
        assertThat(page.orders().get(1).isAsc()).isTrue();
    }

    @Test
    void buildPageDefaultsToAscendingWhenOrderIsBlank() {
        Page<SysUser> page = MyBatisUtils.buildPage(new PageParam(), List.of(new SortingField("createdAt", null)));

        assertThat(page.orders()).hasSize(1);
        assertThat(page.orders().get(0).isAsc()).isTrue();
    }

    @Test
    void buildPageIgnoresUnsafeSortingFieldsAndUnknownOrder() {
        Page<SysUser> page = MyBatisUtils.buildPage(new PageParam(), List.of(
                new SortingField("createdAt; drop table sys_user", "asc"),
                new SortingField("id", "sideways"),
                new SortingField("   ", "asc")
        ));

        assertThat(page.orders()).isEmpty();
    }

    @Test
    void addOrderAppendsOrderByToQueryWrapper() {
        QueryWrapper<SysUser> wrapper = new QueryWrapper<>();
        MyBatisUtils.addOrder(wrapper, List.of(new SortingField("createdAt", "desc")));

        assertThat(wrapper.getSqlSegment()).contains("ORDER BY created_at DESC");
    }

    @Test
    void addOrderAppendsOrderByToLambdaQueryWrapper() {
        LambdaQueryWrapperX<SysUser> wrapper = new LambdaQueryWrapperX<SysUser>()
                .eqIfPresent(SysUser::getUsername, "admin");
        MyBatisUtils.addOrder(wrapper, List.of(
                new SortingField("createdAt", "desc"),
                new SortingField("id", "asc")
        ));

        assertThat(wrapper.getSqlSegment()).contains("ORDER BY created_at DESC, id ASC");
    }

    @Test
    void addOrderRejectsUnsupportedWrapperType() {
        UpdateWrapper<SysUser> wrapper = new UpdateWrapper<>();

        assertThatThrownBy(() -> MyBatisUtils.addOrder(wrapper, List.of(new SortingField("id", "asc"))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("暂不支持的查询包装器类型");
    }

    @Test
    void addOrderIgnoresEmptySortingFields() {
        QueryWrapper<SysUser> wrapper = new QueryWrapper<>();
        MyBatisUtils.addOrder(wrapper, null);

        assertThat(wrapper.getSqlSegment()).isEmpty();
    }
}
