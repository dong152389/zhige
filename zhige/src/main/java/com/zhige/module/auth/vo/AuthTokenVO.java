package com.zhige.module.auth.vo;

import com.zhige.module.user.vo.UserProfileVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录或令牌续期成功后的认证凭证响应视图对象。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthTokenVO {

    private String accessToken;
    private String refreshToken;
    private long expiresIn;
    private UserProfileVO user;
}
