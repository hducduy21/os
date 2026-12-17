package com.orivo.OS.repository;

import com.orivo.OS.service.ProjectCodeAllocator;
import com.orivo.OS.support.TestDatabaseGuard;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Database tests (throwaway test DB, profile {@code test}) for the atomic per-year project code counter
 * (BUG-060): {@link ProjectCodeCounterRepository#next} under concurrency, year rollover, rollback, and the
 * seed changeSet of migration 048. Uses far-future years (>= 3000) and removes them afterwards.
 *
 * @author Claude Code
 */
@SpringBootTest
@ActiveProfiles("test")
class ProjectCodeCounterRepositoryDbTest {

    private static final int YEAR = 3101;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    @Autowired
    private ProjectCodeCounterRepository repository;
    @Autowired
    private ProjectCodeAllocator allocator;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private Clock clock;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        TestDatabaseGuard.check(datasourceUrl);
        tx = new TransactionTemplate(transactionManager);
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM project_code_counters WHERE year >= 3000");
    }

    private int nextCommitted(int year) {
        Integer seq = tx.execute(s -> repository.next(year));
        return seq;
    }

    @Test
    void migration048_appliedAndTableExists() {
        Integer applied = jdbc.queryForObject("SELECT COUNT(*) FROM databasechangelog WHERE id IN "
                + "('048-create-project-code-counters', '048-seed-project-code-counters')", Integer.class);
        assertThat(applied).isEqualTo(2);
    }

    @Test
    void next_firstCallOfYearIs1_thenIncrements() {
        assertThat(nextCommitted(YEAR)).isEqualTo(1);
        assertThat(nextCommitted(YEAR)).isEqualTo(2);
        assertThat(nextCommitted(YEAR)).isEqualTo(3);
    }

    @Test
    void next_yearRollover_newYearRestartsAt1_oldYearKeepsCounting() {
        nextCommitted(YEAR);
        nextCommitted(YEAR);

        assertThat(nextCommitted(YEAR + 1)).isEqualTo(1);
        assertThat(nextCommitted(YEAR)).isEqualTo(3);
        assertThat(nextCommitted(YEAR + 1)).isEqualTo(2);
    }

    @Test
    void next_rolledBack_releasesTheSequence() {
        nextCommitted(YEAR);
        tx.executeWithoutResult(s -> {
            assertThat(repository.next(YEAR)).isEqualTo(2);
            s.setRollbackOnly();
        });

        assertThat(nextCommitted(YEAR)).isEqualTo(2);
    }

    @Test
    void next_parallelTransactions_getDistinctSequentialValues() throws Exception {
        int threads = 12;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                Callable<Integer> task = () -> {
                    start.await();
                    return nextCommitted(YEAR);
                };
                futures.add(pool.submit(task));
            }
            start.countDown();
            List<Integer> seqs = new ArrayList<>();
            for (Future<Integer> f : futures) {
                seqs.add(f.get(30, TimeUnit.SECONDS));
            }

            assertThat(seqs).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(1, threads).boxed().toList());
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT last_seq FROM project_code_counters WHERE year = ?",
                Integer.class, YEAR)).isEqualTo(threads);
    }

    @Test
    void allocator_parallelCreates_distinctSequentialCodes() throws Exception {
        int year = Year.now(clock).getValue();
        int threads = 8;
        Integer before = counter(year);
        int base = before == null ? 0 : before;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<String>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    return tx.execute(s -> allocator.next());
                }));
            }
            start.countDown();
            List<String> codes = new ArrayList<>();
            for (Future<String> f : futures) {
                codes.add(f.get(30, TimeUnit.SECONDS));
            }

            assertThat(codes).containsExactlyInAnyOrderElementsOf(IntStream.rangeClosed(base + 1, base + threads)
                    .mapToObj(seq -> ProjectCodeAllocator.format(year, seq)).toList());
        } finally {
            pool.shutdownNow();
            // restore the real year's counter of the shared test DB
            if (before == null) {
                jdbc.update("DELETE FROM project_code_counters WHERE year = ?", year);
            } else {
                jdbc.update("UPDATE project_code_counters SET last_seq = ? WHERE year = ?", before, year);
            }
        }
    }

    @Test
    void allocator_sameTransaction_consecutiveCodes() {
        // in one rolled-back transaction: two codes from the same counter are consecutive
        tx.executeWithoutResult(s -> {
            String a = allocator.next();
            String b = allocator.next();
            s.setRollbackOnly();
            int seqA = Integer.parseInt(a.substring(a.lastIndexOf('-') + 1));
            int seqB = Integer.parseInt(b.substring(b.lastIndexOf('-') + 1));
            assertThat(seqB).isEqualTo(seqA + 1);
        });
    }

    @Test
    void allocator_withoutTransaction_rejected() {
        assertThatThrownBy(() -> allocator.next()).isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void seedChangeSet_seedsHighestExistingSequencePerYear_keepsHigherCounter() throws Exception {
        String seedSql = seedSql();
        tx.executeWithoutResult(s -> {
            s.setRollbackOnly();
            // a temp table shadows public.projects (pg_temp is searched first), so the seed SQL runs
            // unchanged over controlled codes; everything is rolled back
            jdbc.execute("CREATE TEMP TABLE projects (code VARCHAR(50)) ON COMMIT DROP");
            jdbc.batchUpdate("INSERT INTO projects (code) VALUES (?)", List.of(
                    new Object[]{"FIS-3201-0003"},
                    new Object[]{"FIS-3201-0011"},
                    new Object[]{"FIS-3201-0002"},
                    new Object[]{"FIS-3202-0004"},
                    new Object[]{"FIS-3203-12345"},
                    new Object[]{"FIS-3204-00x1"},
                    new Object[]{"ABC-3205-0001"},
                    new Object[]{null}));
            jdbc.update("INSERT INTO project_code_counters (year, last_seq) VALUES (3202, 9)");

            jdbc.execute(seedSql);

            assertThat(counter(3201)).isEqualTo(11);
            assertThat(counter(3202)).isEqualTo(9);   // existing higher counter kept (GREATEST)
            assertThat(counter(3203)).isEqualTo(12345);
            assertThat(counter(3204)).isNull();      // malformed code ignored
            assertThat(counter(3205)).isNull();      // other prefix ignored
            // next allocation after seeding never collides with an existing code
            assertThat(repository.next(3201)).isEqualTo(12);
        });
        assertThat(counter(3201)).isNull();
    }

    private Integer counter(int year) {
        return jdbc.query("SELECT last_seq FROM project_code_counters WHERE year = ?",
                rs -> rs.next() ? rs.getInt(1) : null, year);
    }

    private static String seedSql() throws Exception {
        try (InputStream in = new ClassPathResource(
                "db/changelog/migrations/048-create-project-code-counters.xml").getInputStream()) {
            var doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
            NodeList sets = doc.getElementsByTagName("changeSet");
            for (int i = 0; i < sets.getLength(); i++) {
                Element set = (Element) sets.item(i);
                if ("048-seed-project-code-counters".equals(set.getAttribute("id"))) {
                    return set.getElementsByTagName("sql").item(0).getTextContent().trim();
                }
            }
        }
        throw new IllegalStateException("seed changeSet not found");
    }
}
