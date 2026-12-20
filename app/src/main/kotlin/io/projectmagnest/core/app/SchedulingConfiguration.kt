package io.projectmagnest.core.app

import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling

/**
 * Runs the contexts' `@Scheduled` jobs, such as auth's daily cleanup of old sessions and counts of wrong attempts.
 * Only the application switches it on; component tests of one context call the jobs directly. A server command
 * (`magnest.command`, see `AdminCommandLine`) runs no jobs.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnExpression("'\${magnest.command:}' == ''")
@EnableScheduling
class SchedulingConfiguration
