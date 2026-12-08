package com.kmab.deft.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoticeCatalogTest {
    @Test fun discoveryKeepsAssetAndJavaResourceNotices() {
        assertTrue(packagedNotice("assets/licenses/literata-OFL.txt"))
        assertTrue(packagedNotice("licenses/juniversalchardet.txt"))
        assertTrue(packagedNotice("META-INF/androidx/annotation/annotation/LICENSE.txt"))
        assertTrue(packagedNotice("META-INF/NOTICE.md"))
        assertTrue(packagedNotice("okhttp3/internal/publicsuffix/NOTICE"))
        assertFalse(packagedNotice("classes.dex"))
        assertFalse(packagedNotice("assets/fonts/literata.woff2"))
    }

    @Test fun fontsAreGroupedTogetherIncludingThoseInsideReadium() {
        assertEquals(NoticeGroup.Fonts, noticeGroup("assets/licenses/literata-OFL.txt"))
        assertEquals(NoticeGroup.Fonts, noticeGroup("assets/licenses/SpaceMono-OFL.txt"))
        assertEquals(NoticeGroup.Fonts, noticeGroup("assets/readium/readium-css/fonts/LICENSE-AccessibleDfa"))
    }

    @Test fun readingEnginesAndTheirNativeLibrariesShareAGroup() {
        assertEquals(NoticeGroup.Engines, noticeGroup("assets/licenses/readium-BSD-3-Clause.txt"))
        assertEquals(NoticeGroup.Engines, noticeGroup("assets/licenses/native-pages.txt"))
        assertEquals(NoticeGroup.Engines, noticeGroup("assets/licenses/libmobi-LGPL-3.0.txt"))
        assertEquals(NoticeGroup.Engines, noticeGroup("assets/licenses/libmobi-notice.txt"))
    }

    @Test fun librariesIncludeJavaResourceNotices() {
        assertEquals(NoticeGroup.Libraries, noticeGroup("META-INF/androidx/room/room-common/LICENSE.txt"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("META-INF/jsoup/LICENSE"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("META-INF/NOTICE.md"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("licenses/juniversalchardet.txt"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("okhttp3/internal/publicsuffix/NOTICE"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("assets/licenses/AndroidSVG-Apache-2.0.txt"))
        assertEquals(NoticeGroup.Libraries, noticeGroup("assets/licenses/jsoup-MIT.txt"))
    }

    @Test fun unknownNoticesFallIntoOtherAndAreNeverDropped() {
        assertEquals(NoticeGroup.Other, noticeGroup("assets/licenses/Lucide-ISC.txt"))
        assertEquals(NoticeGroup.Other, noticeGroup("assets/licenses/something-new.txt"))
        assertEquals(NoticeGroup.Other, noticeGroup("vendor/widget/LICENSE"))
        val paths =
            listOf(
                "assets/licenses/literata-OFL.txt",
                "assets/licenses/readium-BSD-3-Clause.txt",
                "META-INF/jsoup/LICENSE",
                "assets/licenses/something-new.txt",
                "vendor/widget/LICENSE",
            )
        val groups = groupedNotices(paths.map { noticeEntry(it) })
        assertEquals(NoticeGroup.entries, groups.map { it.first })
        assertEquals(paths.toSet(), groups.flatMap { it.second }.map { it.path }.toSet())
    }

    @Test fun emptyGroupsAreLeftOutAndTilesAreSortedByName() {
        val groups =
            groupedNotices(
                listOf("lato-OFL.txt", "bitter-OFL.txt", "inter-OFL.txt")
                    .map { noticeEntry("assets/licenses/$it") },
            )
        assertEquals(listOf(NoticeGroup.Fonts), groups.map { it.first })
        assertEquals(listOf("Bitter", "Inter", "Lato"), groups.single().second.map { it.title })
    }

    @Test fun titlesNameTheComponentWithoutTheLicenseSuffix() {
        assertEquals("Literata", noticeTitle("assets/licenses/literata-OFL.txt"))
        assertEquals("EB Garamond", noticeTitle("assets/licenses/ebgaramond-OFL.txt"))
        assertEquals("Readium", noticeTitle("assets/licenses/readium-BSD-3-Clause.txt"))
        assertEquals("libmobi", noticeTitle("assets/licenses/libmobi-LGPL-3.0.txt"))
        assertEquals("AndroidSVG", noticeTitle("assets/licenses/AndroidSVG-Apache-2.0.txt"))
        assertEquals("Material Icons", noticeTitle("assets/licenses/Material-Icons-Apache-2.0.txt"))
        assertEquals("androidx room-common", noticeTitle("META-INF/androidx/room/room-common/LICENSE.txt"))
        assertEquals("jsoup", noticeTitle("META-INF/jsoup/LICENSE"))
        assertEquals("bundled notice", noticeTitle("META-INF/NOTICE.md"))
        assertEquals("something new", noticeTitle("assets/licenses/something-new.txt"))
    }

    @Test fun licenseKindComesFromTheFileName() {
        assertEquals(LicenseKind.Ofl, licenseKind("assets/licenses/literata-OFL.txt"))
        assertEquals(LicenseKind.Apache2, licenseKind("assets/licenses/AndroidSVG-Apache-2.0.txt"))
        assertEquals(LicenseKind.Bsd3, licenseKind("assets/licenses/readium-BSD-3-Clause.txt"))
        assertEquals(LicenseKind.Mit, licenseKind("assets/licenses/jsoup-MIT.txt"))
        assertEquals(LicenseKind.Isc, licenseKind("assets/licenses/Lucide-ISC.txt"))
        assertEquals(LicenseKind.Lgpl3, licenseKind("assets/licenses/libmobi-LGPL-3.0.txt"))
        assertEquals(LicenseKind.Gpl2Plus, licenseKind("assets/licenses/djvulibre-GPL-2.0+.txt"))
        assertEquals(LicenseKind.Multiple, licenseKind("assets/licenses/native-pages.txt"))
        assertEquals("OFL-1.1", LicenseKind.Ofl.label)
        assertEquals("GPL-2.0+", LicenseKind.Gpl2Plus.label)
    }

    @Test fun licenseKindFallsBackToTheOpeningLines() {
        assertEquals(
            LicenseKind.Ofl,
            licenseKind("assets/readium/fonts/LICENSE-AccessibleDfa", "under the SIL Open Font\nLicense, Version 1.1."),
        )
        assertEquals(
            LicenseKind.Apache2,
            licenseKind("META-INF/androidx/room/room-common/LICENSE.txt", "\n   Apache License\n   Version 2.0"),
        )
        assertEquals(
            LicenseKind.Mit,
            licenseKind("META-INF/jsoup/LICENSE", "The MIT License\n\nCopyright (c) 2009-2026 Jonathan Hedley"),
        )
        assertEquals(
            LicenseKind.Bsd3,
            licenseKind(
                "vendor/widget/LICENSE",
                "Redistribution and use in source and binary forms, with or without modification, are permitted.\n" +
                    "Neither the name of the copyright holder nor the names of its contributors may be used.",
            ),
        )
        assertEquals(LicenseKind.Lgpl, licenseKind("vendor/widget/COPYING", "GNU LESSER GENERAL PUBLIC LICENSE"))
        assertEquals(LicenseKind.Mpl, licenseKind("okhttp3/NOTICE", "subject to the Mozilla Public License, v. 2.0"))
    }

    @Test fun licenseKindIsUnknownWhenNeitherNameNorTextSays() {
        assertNull(licenseKind("assets/licenses/something-new.txt", "All rights reserved."))
        // A short license name inside a longer word is not a match.
        assertNull(licenseKind("assets/licenses/limits.txt"))
    }

    @Test fun tileDescriptionNamesComponentLicenseAndAction() {
        assertEquals(
            "Literata, SIL Open Font License, open license text",
            noticeEntry("assets/licenses/literata-OFL.txt").description,
        )
        assertEquals(
            "something new, open license text",
            noticeEntry("assets/licenses/something-new.txt").description,
        )
    }

    @Test fun tilesSitSideBySideUntilTextIsTooLarge() {
        assertEquals(2, noticeColumns(widthDp = 329f, fontScale = 1f))
        assertEquals(2, noticeColumns(widthDp = 264f, fontScale = 1f))
        assertEquals(2, noticeColumns(widthDp = 329f, fontScale = 1.3f))
        assertEquals(1, noticeColumns(widthDp = 329f, fontScale = 1.5f))
        assertEquals(1, noticeColumns(widthDp = 329f, fontScale = 2f))
        assertEquals(4, noticeColumns(widthDp = 788f, fontScale = 1f))
        assertEquals(4, noticeColumns(widthDp = 2000f, fontScale = 1f))
        assertEquals(1, noticeColumns(widthDp = 120f, fontScale = 1f))
    }
}
