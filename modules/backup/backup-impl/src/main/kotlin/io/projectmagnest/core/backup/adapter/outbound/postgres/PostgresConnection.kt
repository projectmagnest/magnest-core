package io.projectmagnest.core.backup.adapter.outbound.postgres

/**
 * How the PostgreSQL tools reach the database: the server's own JDBC settings as a libpq connection string. The
 * password goes into the tools' environment (`PGPASSWORD`), never onto their command line.
 */
data class PostgresConnection(
    val host: String,
    val port: Int,
    val database: String,
    val user: String,
    val password: String,
) {
    /** `host=… port=… dbname=… user=…`, each value quoted for libpq. */
    fun connectionString(): String =
        listOf("host" to host, "port" to port.toString(), "dbname" to database, "user" to user)
            .joinToString(
                " ",
            ) { (key, value) ->
                "$key='${value.replace(
                    BACKSLASH,
                    BACKSLASH + BACKSLASH,
                ).replace("'", "$BACKSLASH'")}'"
            }

    override fun toString(): String = "PostgresConnection(host=$host, port=$port, database=$database, user=$user)"

    companion object {
        private const val DEFAULT_PORT = 5432
        private const val BACKSLASH = """\"""
        private val JDBC_URL = Regex("""^jdbc:postgresql://([^/:?,]+)(?::(\d+))?/([^?]+)(?:\?.*)?$""")

        /** From `jdbc:postgresql://host[:port]/database[?…]`; other forms (several hosts) are not supported. */
        fun fromJdbc(
            url: String,
            user: String,
            password: String,
        ): PostgresConnection {
            val match =
                requireNotNull(JDBC_URL.matchEntire(url)) {
                    "The copy before an update needs a database URL like jdbc:postgresql://host:5432/magnest"
                }
            val (host, port, database) = match.destructured
            return PostgresConnection(host, port.toIntOrNull() ?: DEFAULT_PORT, database, user, password)
        }
    }
}
