package com.zhige.security;

import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.digest.BCrypt;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zhige.config.ZhigeProperties;
import com.zhige.module.user.entity.SysUser;
import com.zhige.module.user.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Locale;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final ZhigeProperties zhigeProperties;
    private final SysUserMapper sysUserMapper;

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
            log.warn("Admin bootstrap skipped because zhige.admin.username/email/password is blank");
            return;
        }
        String normalizedEmail = email.toLowerCase(Locale.ROOT);

        Long adminCount = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getRole, "ADMIN"));
        if (adminCount != null && adminCount > 0) {
            log.info("Admin bootstrap skipped: {} ADMIN account(s) already exist", adminCount);
            return;
        }

        Long conflictCount = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username)
                .or()
                .eq(SysUser::getEmail, normalizedEmail));
        if (conflictCount != null && conflictCount > 0) {
            log.warn("Admin bootstrap skipped: username '{}' or email '{}' already exists", username, normalizedEmail);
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
                .build();
        sysUserMapper.insert(admin);
        log.info("Bootstrapped initial ADMIN account: username={}, email={}", username, normalizedEmail);
    }
}
