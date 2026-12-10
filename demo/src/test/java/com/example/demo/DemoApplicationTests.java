package com.example.demo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true",
		disabledReason = "默认单测不依赖 MySQL;需要时设置 RUN_DB_TESTS=true 并配置 DB_PASSWORD")
class DemoApplicationTests {

	@Test
	void contextLoads() {
	}

}
