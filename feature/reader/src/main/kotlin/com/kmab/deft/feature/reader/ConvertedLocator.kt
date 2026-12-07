package com.kmab.deft.feature.reader

import org.readium.r2.shared.publication.Locator

private const val VERSION = "deftConverterVersion"

internal fun Locator.forVersion(version: Int?): Locator =
    if (version == null) {
        this
    } else {
        copy(locations = locations.copy(otherLocations = locations.otherLocations + (VERSION to version)))
    }

internal fun Locator.matchesVersion(version: Int?): Boolean =
    version == null || (locations.otherLocations[VERSION] as? Number)?.toInt()?.let { it == version } != false
