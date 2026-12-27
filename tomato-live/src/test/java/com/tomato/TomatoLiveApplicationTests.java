package com.tomato;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "outbox.publisher.enabled=false")
class TomatoLiveApplicationTests {

	@Test
	void contextLoads() {
	}

}
