package com.metamong.memorytrace.cases.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.metamong.memorytrace.testdb.IntegrationTestSupport;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** 샘플 데이터의 검증과 상태 반영. 반영 트랜잭션이 REQUIRES_NEW이므로 @Transactional을 붙이지 않는다. */
class CaseValidationIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private CaseValidationService validation;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("CASE 1~3은 통과하고, 위반 사건만 INVALID가 되며, 고치면 VALID로 돌아온다. is_enabled는 불변")
    void validatesSampleDataAndRecovers() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            verifyTestDatabase(connection);
        }
        List<Boolean> enabled = enabled();

        validation.validateAll();
        assertThat(statuses()).containsExactly("VALID", "VALID", "VALID");

        Long answer = jdbc.queryForObject(
                "SELECT answer_pokemon_id FROM case_file WHERE case_code = 'CASE03'", Long.class);
        Long other = jdbc.queryForObject("""
                SELECT s.pokemon_id FROM case_suspect s JOIN case_file c ON c.case_id = s.case_id
                WHERE c.case_code = 'CASE03' AND s.pokemon_id <> c.answer_pokemon_id
                ORDER BY s.pokemon_id LIMIT 1
                """, Long.class);
        try {
            jdbc.update("UPDATE case_file SET answer_pokemon_id = ? WHERE case_code = 'CASE03'", other);
            validation.validateAll();
            assertThat(statuses()).containsExactly("VALID", "VALID", "INVALID");
        } finally {
            jdbc.update("UPDATE case_file SET answer_pokemon_id = ? WHERE case_code = 'CASE03'", answer);
        }

        validation.validateAll();
        assertThat(statuses()).containsExactly("VALID", "VALID", "VALID");
        assertThat(enabled()).isEqualTo(enabled);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM case_file WHERE validated_at IS NULL", Integer.class)).isZero();
    }

    private List<String> statuses() {
        return jdbc.queryForList("SELECT validation_status FROM case_file ORDER BY case_code", String.class);
    }

    private List<Boolean> enabled() {
        return jdbc.queryForList("SELECT is_enabled FROM case_file ORDER BY case_code", Boolean.class);
    }
}
