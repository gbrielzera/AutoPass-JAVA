package com.autopass;

import org.springframework.boot.SpringApplication;

public class TestAutopassApplication {

	public static void main(String[] args) {
		SpringApplication.from(AutopassApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
