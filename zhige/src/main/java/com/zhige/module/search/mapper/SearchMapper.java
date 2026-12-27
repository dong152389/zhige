package com.zhige.module.search.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.module.search.model.SearchDocRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基于 MySQL 的全文兜底检索 Mapper 接口。
 */
@Mapper
public interface SearchMapper {

    /**
     * 按转义后的关键词在已发布文档标题与正文中执行分页模糊检索，标题命中优先排序。
     *
     * @param page           MyBatis-Plus 分页参数对象
     * @param keyword        已执行 {@code LIKE} 特殊字符转义的检索关键词
     * @param includePrivate 是否包含私密（{@code PRIVATE}）文档
     * @return 匹配的文档检索行分页结果
     */
    @Select("""
            <script>
            SELECT
              n.id AS docId,
              n.slug AS docSlug,
              n.title AS title,
              n.visibility AS visibility,
              c.published_content AS publishedContent,
              COALESCE(n.last_published_at, n.updated_at) AS updatedAt
            FROM doc_node n
            INNER JOIN doc_content c ON c.doc_id = n.id
            WHERE n.deleted_ts = 0
              AND n.node_type = 'DOC'
              AND n.is_published = 1
              <if test="!includePrivate">
                AND n.visibility = 'PUBLIC'
              </if>
              AND (
                n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                OR c.published_content LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
              )
            ORDER BY
              CASE WHEN n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!' THEN 0 ELSE 1 END,
              COALESCE(n.last_published_at, n.updated_at) DESC,
              n.id DESC
            </script>
            """)
    Page<SearchDocRow> searchDocs(
            Page<SearchDocRow> page,
            @Param("keyword") String keyword,
            @Param("includePrivate") boolean includePrivate
    );
}
