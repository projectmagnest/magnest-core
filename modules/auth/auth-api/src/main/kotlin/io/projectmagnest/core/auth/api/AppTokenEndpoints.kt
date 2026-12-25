package io.projectmagnest.core.auth.api

/**
 * Several [AppTokenEndpoint]s declared as one bean, for a module that opens many endpoints to apps (CORE-AUTH-13):
 * the auth module collects these together with the single [AppTokenEndpoint] beans. The same rules apply; an endpoint
 * listed twice with different scopes is open with either.
 */
class AppTokenEndpoints(
    val endpoints: List<AppTokenEndpoint>,
)
