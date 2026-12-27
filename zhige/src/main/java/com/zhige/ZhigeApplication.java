package com.zhige;

import com.zhige.config.ZhigeProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

/**
 * 知阁（ZhiGe）后端应用启动入口类。
 * <p>
 * 负责启用 Spring Boot 自动配置、扫描 MyBatis-Plus Mapper 接口并绑定 {@link ZhigeProperties} 配置属性。
 */
@SpringBootApplication
@MapperScan("com.zhige.module.**.mapper")
@EnableConfigurationProperties(ZhigeProperties.class)
public class ZhigeApplication {

    /**
     * 启动知阁后端 Spring Boot 应用。
     *
     * @param args 命令行启动参数
     */
    public static void main(String[] args) {
        SpringApplication.run(ZhigeApplication.class, args);
    }
}
