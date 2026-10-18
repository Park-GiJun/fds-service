package com.gijun.fds.shared.infrastructure.persistence

import com.gijun.fds.shared.application.port.outbound.TransactionPort
import io.r2dbc.pool.ConnectionPool
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.transactions.TransactionManager
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.ConfigurationProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean

/**
 * DB 접속 설정 (`fds.db.*`, config-repo 의 `<service>.yml`). 값은 환경변수에서만 오고 기본값이 없다.
 *
 * @property url `r2dbc:postgresql://${<SVC>_DB}` (naming §8)
 */
@ConfigurationProperties("fds.db")
data class FdsDbProperties(
    val url: String,
    val username: String,
    val password: String,
    val poolSize: Int = 10,
) {
    init {
        require(url.startsWith("r2dbc:postgresql://")) { "fds.db.url 은 r2dbc:postgresql:// 로 시작해야 한다 (JDBC 금지, ADR-0006)" }
        require(poolSize > 0) { "fds.db.pool-size 는 1 이상이어야 한다: $poolSize" }
    }
}

/** `fds.db.url`이 있는 서비스에 커넥션 풀 · `R2dbcDatabase` · [TransactionPort]를 만든다. */
@AutoConfiguration
@ConditionalOnProperty(prefix = "fds.db", name = ["url"])
@EnableConfigurationProperties(FdsDbProperties::class)
class FdsPersistenceAutoConfiguration {
    @Bean(destroyMethod = "dispose")
    fun fdsConnectionPool(properties: FdsDbProperties): ConnectionPool =
        ExposedDatabases.pool(properties.url, properties.username, properties.password, properties.poolSize)

    @Bean(destroyMethod = "")
    fun fdsR2dbcDatabase(pool: ConnectionPool): R2dbcDatabase = ExposedDatabases.connect(pool)

    @Bean
    fun transactionPort(database: R2dbcDatabase): TransactionPort = ExposedTransactionAdapter(database)

    @Bean
    fun fdsR2dbcDatabaseUnregister(database: R2dbcDatabase): AutoCloseable =
        AutoCloseable { TransactionManager.closeAndUnregister(database) }
}
