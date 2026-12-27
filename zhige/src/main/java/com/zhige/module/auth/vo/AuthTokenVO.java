package com.zhige.module.auth.vo;

import com.zhige.module.user.vo.UserProfileVO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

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
