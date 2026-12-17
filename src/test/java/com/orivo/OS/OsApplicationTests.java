package com.orivo.OS;

import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Boots the full application context against the isolated test database (profile {@code test},
 * see {@code docker/docker-compose.test.yml}); never against the dev database {@code os_db}.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class OsApplicationTests {

	@Value("${spring.datasource.url}")
	private String datasourceUrl;

	@Test
	void contextLoads() {
		TestDatabaseGuard.check(datasourceUrl);
		assertFalse(datasourceUrl.contains("/" + TestDatabaseGuard.FORBIDDEN_DB));
	}

}
