package com.enalab.igreja;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

@Modulithic
@SpringBootApplication
public class IgrejaApplication {
    public static void main(String[] args) {
        SpringApplication.run(IgrejaApplication.class, args);
    }
}
