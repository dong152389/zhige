package com.zhige.module.search.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.module.search.model.SearchDocRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SearchMapper {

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
