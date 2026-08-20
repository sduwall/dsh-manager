package com.dsh.manager;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 客户端管控端后端启动类。
 *
 * <p>负责客户端状态上报（LOGIN/HEARTBEAT/CLOSE）、查询统计、定时任务（超时检测/分区维护）。
 */
@SpringBootApplication
@MapperScan("com.dsh.manager.repository")
@EnableScheduling
public class DshManagerApplication {

    public static void main(String[] args) {
        SpringApplication.run(DshManagerApplication.class, args);
    }
}
