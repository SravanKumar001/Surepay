package com.surepay;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SurepayBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(SurepayBackendApplication.class, args);
	}

}
