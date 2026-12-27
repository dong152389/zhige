package com.zhige.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageVO<T> {

    private List<T> records;
    private long total;
    private long page;
    private long size;

    public static <T> PageVO<T> of(List<T> records, long total, long page, long size) {
        return new PageVO<>(records, total, page, size);
    }
}
