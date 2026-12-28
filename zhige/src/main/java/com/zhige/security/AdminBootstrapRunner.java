package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Locale;

/**
 * 启动时初始化默认管理员账号的运行器。
 * <p>
 * 仅在 {@code zhige.admin.init-enabled=true} 且数据库中尚无管理员账号时执行创建，避免覆盖已有账号。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final ZhigeProperties zhigeProperties;
    private final SysUserMapper sysUserMapper;

    /**
     * 在应用启动完成后按配置检查并初始化默认 {@code ADMIN} 账号。
     *
     * @param args Spring Boot 应用启动参数
     */
    @Override
    public void run(ApplicationArguments args) {
        ZhigeProperties.Admin adminConfig = zhigeProperties.getAdmin();
        if (!adminConfig.isInitEnabled()) {
            return;
        }
        String username = StrUtil.trim(adminConfig.getUsername());
        String email = StrUtil.trim(adminConfig.getEmail());
        String password = adminConfig.getPassword();
        if (StrUtil.hasBlank(username, email, password)) {
            log.warn("跳过管理员账号初始化：zhige.admin.username/email/password 存在空值");
            return;
        }
        String normalizedEmail = email.toLowerCase(Locale.ROOT);

        Long adminCount = sysUserMapper.selectCount(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getRole, "ADMIN"));
        if (adminCount != null && adminCount > 0) {
            log.info("跳过管理员账号初始化：已存在 {} 个 ADMIN 账号", adminCount);
            return;
        }

        Long conflictCount = sysUserMapper.selectCount(new LambdaQueryWrapperX<SysUser>()
                .eq(SysUser::getUsername, username)
                .or()
                .eq(SysUser::getEmail, normalizedEmail));
        if (conflictCount != null && conflictCount > 0) {
            log.warn("跳过管理员账号初始化：用户名 '{}' 或邮箱 '{}' 已存在", username, normalizedEmail);
            return;
        }

        SysUser admin = SysUser.builder()
                .username(username)
                .email(normalizedEmail)
                .passwordHash(BCrypt.hashpw(password))
                .nickname(StrUtil.blankToDefault(StrUtil.trim(adminConfig.getNickname()), "管理员"))
                .avatarUrl("")
                .bio("")
                .role("ADMIN")
                .status(1)
                .mustChangeCredentials(true)
                .build();
        sysUserMapper.insert(admin);
        log.info("已初始化默认 ADMIN 账号：username={}, email={}", username, normalizedEmail);
    }
}
