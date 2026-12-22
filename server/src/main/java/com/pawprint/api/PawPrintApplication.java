package com.pawprint.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 爪印后端服务启动类。
 * 单独进程运行，监听 8090，使用内嵌 H2 文件数据库，数据落在 server/data 目录。
 */
@SpringBootApplication
public class PawPrintApplication {

    public static void main(String[] args) {
        SpringApplication.run(PawPrintApplication.class, args);
    }
}
