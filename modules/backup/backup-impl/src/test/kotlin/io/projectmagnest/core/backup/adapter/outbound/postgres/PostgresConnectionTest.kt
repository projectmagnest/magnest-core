package io.projectmagnest.core.backup.adapter.outbound.postgres

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import org.junit.jupiter.api.Test

class PostgresConnectionTest {
    @Test
    fun `reads the server's JDBC URL`() {
        PostgresConnection.fromJdbc("jdbc:postgresql://postgres:5432/magnest", "magnest", "pw") shouldBe
            PostgresConnection("postgres", 5432, "magnest", "magnest", "pw")
        PostgresConnection.fromJdbc("jdbc:postgresql://db/magnest?sslmode=disable", "u", "p").port shouldBe 5432
    }

    @Test
    fun `refuses URLs the tools cannot use`() {
        shouldThrow<IllegalArgumentException> { PostgresConnection.fromJdbc("jdbc:postgresql://a,b/magnest", "u", "p") }
    }

    @Test
    fun `quotes values and never shows the password`() {
        val connection = PostgresConnection("db", 5432, "it's", "u", "secret")

        connection.connectionString() shouldBe "host='db' port='5432' dbname='it\\'s' user='u'"
        connection.toString() shouldNotContain "secret"
    }
}
