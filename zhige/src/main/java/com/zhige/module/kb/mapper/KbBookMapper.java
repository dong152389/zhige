package com.zhige.module.kb.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhige.module.kb.entity.KbBook;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface KbBookMapper extends BaseMapper<KbBook> {

    @Update("UPDATE kb_book SET like_count = like_count + 1 WHERE id = #{bookId} AND deleted_ts = 0")
    int incrementLikeCount(@Param("bookId") Long bookId);

    @Update("UPDATE kb_book SET like_count = GREATEST(like_count - 1, 0) WHERE id = #{bookId} AND deleted_ts = 0")
    int decrementLikeCount(@Param("bookId") Long bookId);

    @Update("UPDATE kb_book SET star_count = star_count + 1 WHERE id = #{bookId} AND deleted_ts = 0")
    int incrementStarCount(@Param("bookId") Long bookId);

    @Update("UPDATE kb_book SET star_count = GREATEST(star_count - 1, 0) WHERE id = #{bookId} AND deleted_ts = 0")
    int decrementStarCount(@Param("bookId") Long bookId);

    @Update("UPDATE kb_book SET view_count = view_count + 1 WHERE id = #{bookId} AND deleted_ts = 0")
    int incrementViewCount(@Param("bookId") Long bookId);

    @Select("""
            <script>
            SELECT b.*
            FROM kb_book b
            INNER JOIN sys_user u ON u.id = b.owner_id
            WHERE b.visibility = 'PUBLIC'
              AND b.show_in_plaza = 1
              AND b.audit_status = 'NORMAL'
              AND b.deleted_ts = 0
              AND u.status = 1
              <if test="category != null and category != ''">
                AND b.category = #{category}
              </if>
              <if test="keyword != null and keyword != ''">
                AND (
                  b.name LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR b.description LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                )
              </if>
            ORDER BY
              <choose>
                <when test="sort == 'hot'">
                  b.like_count DESC, b.star_count DESC, b.view_count DESC, b.updated_at DESC, b.id DESC
                </when>
                <when test="sort == 'latest'">
                  b.updated_at DESC, b.id DESC
                </when>
                <otherwise>
                  b.is_featured DESC, b.like_count DESC, b.updated_at DESC, b.id DESC
                </otherwise>
              </choose>
            </script>
            """)
    Page<KbBook> selectPlazaBooks(
            Page<KbBook> page,
            @Param("category") String category,
            @Param("sort") String sort,
            @Param("keyword") String keyword
    );

    @Select("""
            <script>
            SELECT b.*
            FROM kb_book b
            LEFT JOIN sys_user u ON u.id = b.owner_id
            WHERE b.deleted_ts = 0
              <if test="auditStatus != null and auditStatus != ''">
                AND b.audit_status = #{auditStatus}
              </if>
              <if test="visibility != null and visibility != ''">
                AND b.visibility = #{visibility}
              </if>
              <if test="keyword != null and keyword != ''">
                AND (
                  b.name LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR b.slug LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                  OR u.username LIKE CONCAT('%', #{keyword}, '%') ESCAPE '!'
                )
              </if>
            ORDER BY b.updated_at DESC, b.id DESC
            </script>
            """)
    Page<KbBook> selectAdminBooks(
            Page<KbBook> page,
            @Param("keyword") String keyword,
            @Param("auditStatus") String auditStatus,
            @Param("visibility") String visibility
    );
}
