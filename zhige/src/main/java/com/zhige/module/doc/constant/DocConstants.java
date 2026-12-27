package com.zhige.module.doc.constant;

import java.util.Set;
import java.util.regex.Pattern;

public final class DocConstants {

    public static final String NODE_TYPE_DOC = "DOC";
    public static final String NODE_TYPE_GROUP = "GROUP";
    public static final String NODE_TYPE_LINK = "LINK";

    public static final Set<String> ALLOWED_NODE_TYPES = Set.of(
            NODE_TYPE_DOC,
            NODE_TYPE_GROUP,
            NODE_TYPE_LINK
    );

    public static final String VISIBILITY_PUBLIC = "PUBLIC";
    public static final String VISIBILITY_PRIVATE = "PRIVATE";

    public static final Set<String> ALLOWED_VISIBILITIES = Set.of(
            VISIBILITY_PUBLIC,
            VISIBILITY_PRIVATE
    );

    public static final String DELETE_SOURCE_DIRECT = "DIRECT";
    public static final String DELETE_SOURCE_CASCADE = "CASCADE";

    public static final long ROOT_PARENT_ID = 0L;
    public static final int MAX_DEPTH = 4;
    public static final int SORT_STEP = 10;
    public static final int MAX_VERSION_COUNT = 50;
    public static final long MAX_MARKDOWN_IMPORT_BYTES = 5L * 1024 * 1024;
    public static final int DEFAULT_EXCERPT_LENGTH = 160;
    public static final int MAX_EXCERPT_LENGTH = 280;

    public static final Pattern SLUG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{1,64}$");

    private DocConstants() {
    }
}
