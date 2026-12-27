package com.zhige.module.doc.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerifyBookPasswordRequest {

    @NotBlank(message = "访问密码不能为空")
    private String password;
}
