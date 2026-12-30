package com.kanz.server

import io.ktor.server.application.Application
import io.ktor.server.routing.*
import io.ktor.server.testing.testApplication
import kotlin.test.*

class OpenApiTest {
    @Test fun theDescriptionListsExactlyTheRoutesThatExist() = testApplication {
        val config = Postgres.config(); lateinit var app: Application
        Db(config).use { db ->
            application { app = this; kanz(Services(config, db, FakeMail(), null, TestClock())) }
            startApplication()
            val real = app.routing { }.getAllRoutes().map { route ->
                val parts = generateSequence(route as RoutingNode) { it.parent }.map { it.selector }.toList().asReversed()
                val path = parts.joinToString("") { when (it) { is PathSegmentConstantRouteSelector -> "/${it.value}"; is PathSegmentParameterRouteSelector -> "/{${it.name}}"; else -> "" } }
                "${parts.filterIsInstance<HttpMethodRouteSelector>().single().method.value} $path"
            }.filter { "/v1/" in it }.map { it.replace("/v1", "") }.toSet()
            var path = ""; val written = mutableSetOf<String>()
            javaClass.getResource("/openapi.yaml")!!.readText().substringAfter("\npaths:").substringBefore("\ncomponents:").lines().forEach { line ->
                Regex("""^ {2}(/\S*):$""").find(line)?.let { path = it.groupValues[1] }
                Regex("""^ {4}(get|post|put|patch|delete):$""").find(line)?.let { written += "${it.groupValues[1].uppercase()} $path" }
            }
            assertEquals(real.sorted(), written.sorted())
        }
    }
}
