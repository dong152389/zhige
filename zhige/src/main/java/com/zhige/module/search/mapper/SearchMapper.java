package com.zhige.module.search.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.module.search.model.SearchDocRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SearchMapper {

    @Select("""
            SELECT
              n.id AS docId,
              n.book_id AS bookId,
              u.username AS ownerUsername,
              b.slug AS bookSlug,
              b.name AS bookName,
              n.slug AS docSlug,
              n.title AS title,
              c.published_content AS publishedContent,
              COALESCE(n.last_published_at, n.updated_at) AS updatedAt
            FROM doc_node n
            INNER JOIN doc_content c ON c.doc_id = n.id
            INNER JOIN kb_book b ON b.id = n.book_id
            INNER JOIN sys_user u ON u.id = b.owner_id
            WHERE n.deleted_ts = 0
              AND n.node_type = 'DOC'
              AND n.is_published = 1
              AND b.deleted_ts = 0
              AND b.visibility = 'PUBLIC'
              AND b.show_in_plaza = 1
              AND b.audit_status = 'NORMAL'
              AND u.status = 1
              AND (
                n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                OR c.published_content LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                OR b.name LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
              )
            ORDER BY
              CASE WHEN n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!' THEN 0 ELSE 1 END,
              COALESCE(n.last_published_at, n.updated_at) DESC,
              n.id DESC
            """)
    Page<SearchDocRow> searchPlazaDocs(Page<SearchDocRow> page, @Param("keyword") String keyword);

    @Select("""
            SELECT
              n.id AS docId,
              n.book_id AS bookId,
              u.username AS ownerUsername,
              b.slug AS bookSlug,
              b.name AS bookName,
              n.slug AS docSlug,
              n.title AS title,
              c.published_content AS publishedContent,
              COALESCE(n.last_published_at, n.updated_at) AS updatedAt
            FROM doc_node n
            INNER JOIN doc_content c ON c.doc_id = n.id
            INNER JOIN kb_book b ON b.id = n.book_id
            INNER JOIN sys_user u ON u.id = b.owner_id
            WHERE n.book_id = #{bookId}
              AND n.deleted_ts = 0
              AND n.node_type = 'DOC'
              AND n.is_published = 1
              AND b.deleted_ts = 0
              AND (
                n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                OR c.published_content LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
              )
            ORDER BY
              CASE WHEN n.title LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!' THEN 0 ELSE 1 END,
              COALESCE(n.last_published_at, n.updated_at) DESC,
              n.id DESC
            """)
    Page<SearchDocRow> searchBookDocs(
            Page<SearchDocRow> page,
            @Param("bookId") Long bookId,
            @Param("keyword") String keyword
    );
}
