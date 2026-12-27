package com.zhige;

import com.zhige.config.ZhigeProperties;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@MapperScan("com.zhige.module.**.mapper")
@EnableConfigurationProperties(ZhigeProperties.class)
public class ZhigeApplication {

    public static void main(String[] args) {
        SpringApplication.run(ZhigeApplication.class, args);
    }
}
