package com.zhige.module.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.doc.entity.DocNode;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface DocNodeMapper extends BaseMapper<DocNode> {

    @Select("""
            <script>
            SELECT book_id AS bookId, COUNT(*) AS docCount
            FROM doc_node
            WHERE deleted_ts = 0
              AND node_type = 'DOC'
              AND book_id IN
              <foreach collection="bookIds" item="id" open="(" separator="," close=")">
                #{id}
              </foreach>
            GROUP BY book_id
            </script>
            """)
    List<BookDocCount> countActiveDocsByBookIds(@Param("bookIds") Collection<Long> bookIds);

    @Select("""
            <script>
            SELECT book_id AS bookId, COUNT(*) AS docCount
            FROM doc_node
            WHERE deleted_ts = 0
              AND node_type = 'DOC'
              AND is_published = 1
              AND book_id IN
              <foreach collection="bookIds" item="id" open="(" separator="," close=")">
                #{id}
              </foreach>
            GROUP BY book_id
            </script>
            """)
    List<BookDocCount> countPublishedDocsByBookIds(@Param("bookIds") Collection<Long> bookIds);

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    class BookDocCount {
        private Long bookId;
        private Long docCount;
    }
}
