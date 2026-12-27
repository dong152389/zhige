package com.zhige.module.kb.constant;

import java.util.Set;
import java.util.regex.Pattern;

public final class KbConstants {

    public static final String CATEGORY_TECH = "TECH";
    public static final String CATEGORY_PRODUCT = "PRODUCT";
    public static final String CATEGORY_DESIGN = "DESIGN";
    public static final String CATEGORY_OPS = "OPS";
    public static final String CATEGORY_AI = "AI";
    public static final String CATEGORY_LIFE = "LIFE";
    public static final String CATEGORY_OTHER = "OTHER";

    public static final Set<String> ALLOWED_CATEGORIES = Set.of(
            CATEGORY_TECH,
            CATEGORY_PRODUCT,
            CATEGORY_DESIGN,
            CATEGORY_OPS,
            CATEGORY_AI,
            CATEGORY_LIFE,
            CATEGORY_OTHER
    );

    public static final String VISIBILITY_PUBLIC = "PUBLIC";
    public static final String VISIBILITY_PASSWORD = "PASSWORD";
    public static final String VISIBILITY_PRIVATE = "PRIVATE";

    public static final Set<String> ALLOWED_VISIBILITIES = Set.of(
            VISIBILITY_PUBLIC,
            VISIBILITY_PASSWORD,
            VISIBILITY_PRIVATE
    );

    public static final String AUDIT_STATUS_NORMAL = "NORMAL";
    public static final String AUDIT_STATUS_TAKEDOWN = "TAKEDOWN";

    public static final String ACTION_LIKE = "LIKE";
    public static final String ACTION_STAR = "STAR";

    public static final String BOOK_ACCESS_TOKEN_HEADER = "X-Book-Access-Token";

    public static final Pattern SLUG_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]{2,64}$");
    public static final int ACCESS_PASSWORD_MIN_LEN = 4;
    public static final int ACCESS_PASSWORD_MAX_LEN = 32;

    private KbConstants() {
    }
}
