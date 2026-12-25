package io.projectmagnest.core.updates.domain

import io.projectmagnest.core.common.error.ConflictException
import io.projectmagnest.core.common.error.ForbiddenException
import io.projectmagnest.core.common.error.RuleViolationException

/** Only the version offered can be installed: a published release newer than this one (CORE-UPD-4). */
class NotOfferedException(
    version: String,
) : RuleViolationException("updates.not-offered", "Magnest $version is not offered to this server.")

/** Without the updater, Magnest is updated by hand (CORE-UPD-7). */
class UpdaterMissingException : ConflictException("updates.updater-missing", "The updater is not installed.")

/** One update at a time (CORE-UPD-4). */
class UpdateAlreadyRunningException : ConflictException("updates.already-running", "An update is already running.")

/** Only admins update (CORE-UPD-4). */
class UpdateAdminRequiredException : ForbiddenException("updates.admin-required", "Only admins can update Magnest.")
